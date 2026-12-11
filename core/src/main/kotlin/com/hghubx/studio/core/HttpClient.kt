package com.hghubx.studio.core

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class HttpResponse(
    val status: Int,
    val body: String,
    val contentType: String,
    val latencyMs: Long,
)

object HttpClient {
    const val CHROME_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    @Volatile
    private var customProxySpec: String = ""

    @Volatile
    private var sharedClient: OkHttpClient = buildClient("", ignoreTls = false)

    @Volatile
    private var sharedInsecureClient: OkHttpClient = buildClient("", ignoreTls = true)

    fun setCustomProxy(raw: String) {
        val trimmed = raw.trim()
        if (trimmed == customProxySpec) return
        customProxySpec = trimmed
        sharedClient = buildClient(trimmed, ignoreTls = false)
        sharedInsecureClient = buildClient(trimmed, ignoreTls = true)
    }

    fun cancelAll() {
        sharedClient.dispatcher.cancelAll()
        sharedInsecureClient.dispatcher.cancelAll()
    }

    private fun parseProxy(spec: String): Proxy? {
        if (spec.isBlank()) return null
        val cleaned = spec.removePrefix("http://").removePrefix("https://").substringBefore("/")
        val colon = cleaned.lastIndexOf(':')
        if (colon <= 0 || colon >= cleaned.length - 1) return null
        val host = cleaned.substring(0, colon)
        val port = cleaned.substring(colon + 1).toIntOrNull() ?: return null
        return Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
    }

    private fun buildClient(proxySpec: String, ignoreTls: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)

        parseProxy(proxySpec)?.let { builder.proxy(it) }

        if (ignoreTls) {
            try {
                val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                })
                val sslContext = SSLContext.getInstance("TLS")
                sslContext.init(null, trustAll, SecureRandom())
                builder.sslSocketFactory(sslContext.socketFactory, trustAll[0] as X509TrustManager)
                builder.hostnameVerifier { _, _ -> true }
            } catch (_: Exception) {
            }
        }
        return builder.build()
    }

    private fun clientWithTimeout(timeoutMs: Int, ignoreTls: Boolean): OkHttpClient {
        val base = if (ignoreTls) sharedInsecureClient else sharedClient
        val ms = timeoutMs.coerceIn(1000, 120000).toLong()
        return base.newBuilder()
            .connectTimeout(ms, TimeUnit.MILLISECONDS)
            .readTimeout(ms, TimeUnit.MILLISECONDS)
            .writeTimeout(ms, TimeUnit.MILLISECONDS)
            .build()
    }

    fun fetch(
        url: String,
        accept: String = "*/*",
        referer: String? = null,
        timeoutMs: Int = 10000,
        maxBodyBytes: Int = 4 * 1024 * 1024,
        ignoreTlsErrors: Boolean = true,
    ): HttpResponse {
        val t0 = System.nanoTime()
        val reqBuilder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", CHROME_UA)
            .header("Accept", accept)
        if (!referer.isNullOrBlank()) reqBuilder.header("Referer", referer)

        clientWithTimeout(timeoutMs, ignoreTlsErrors).newCall(reqBuilder.build()).execute().use { resp ->
            val lat = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            val ct = resp.header("Content-Type") ?: ""
            val bytes = resp.body?.source()?.let { src ->
                src.request(maxBodyBytes.toLong())
                val buf = src.buffer.snapshot()
                val take = minOf(buf.size, maxBodyBytes)
                buf.substring(0, take).utf8()
            } ?: ""
            return HttpResponse(resp.code, bytes, ct, lat)
        }
    }

    fun headOrRangeStatus(url: String, referer: String?, timeoutMs: Int = 5000): Int {
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", CHROME_UA)
                .header("Range", "bytes=0-1023")
            if (!referer.isNullOrBlank()) reqBuilder.header("Referer", referer)
            clientWithTimeout(timeoutMs, ignoreTls = true).newCall(reqBuilder.build()).execute().use { resp ->
                resp.code
            }
        } catch (_: Exception) {
            0
        }
    }

    fun postJson(
        url: String,
        jsonBody: String,
        bearerToken: String? = null,
        timeoutMs: Int = 45000,
    ): HttpResponse {
        val t0 = System.nanoTime()
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val reqBuilder = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(mediaType))
            .header("User-Agent", CHROME_UA)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
        if (!bearerToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $bearerToken")
        }
        clientWithTimeout(timeoutMs, ignoreTls = false).newCall(reqBuilder.build()).execute().use { resp ->
            val lat = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
            val ct = resp.header("Content-Type") ?: ""
            val bodyStr = resp.body?.string() ?: ""
            return HttpResponse(resp.code, bodyStr, ct, lat)
        }
    }
}
