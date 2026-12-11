package com.hghubx.studio.core

import com.hghubx.studio.platform.PlatformHttpClient

data class HttpResponse(
    val status: Int,
    val body: String,
    val contentType: String,
    val latencyMs: Long,
)

object HttpClient {
    const val CHROME_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun setCustomProxy(raw: String) = PlatformHttpClient.setCustomProxy(raw)

    fun cancelAll() = PlatformHttpClient.cancelAll()

    fun fetch(
        url: String,
        accept: String = "*/*",
        referer: String? = null,
        timeoutMs: Int = 10000,
        maxBodyBytes: Int = 4 * 1024 * 1024,
        ignoreTlsErrors: Boolean = true,
    ): HttpResponse = PlatformHttpClient.fetch(
        url = url,
        accept = accept,
        referer = referer,
        timeoutMs = timeoutMs,
        maxBodyBytes = maxBodyBytes,
        ignoreTlsErrors = ignoreTlsErrors,
    )

    fun headOrRangeStatus(url: String, referer: String?, timeoutMs: Int = 5000): Int =
        PlatformHttpClient.headOrRangeStatus(url = url, referer = referer, timeoutMs = timeoutMs)

    fun postJson(
        url: String,
        jsonBody: String,
        bearerToken: String? = null,
        timeoutMs: Int = 45000,
    ): HttpResponse = PlatformHttpClient.postJson(
        url = url,
        jsonBody = jsonBody,
        bearerToken = bearerToken,
        timeoutMs = timeoutMs,
    )
}
