@file:OptIn(ExperimentalForeignApi::class)

package com.hghubx.studio.platform

import com.hghubx.studio.core.HttpClient
import com.hghubx.studio.core.HttpResponse
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLAuthenticationChallenge
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionAuthChallengeDisposition
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionAuthChallengeUseCredential
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionDelegateProtocol
import platform.Foundation.credentialForTrust
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.NSObject
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import kotlin.time.TimeSource

actual object PlatformHttpClient {
    private val lock = PlatformLock()
    private var customProxySpec: String = ""
    private val activeTasks = mutableSetOf<NSURLSessionDataTask>()

    private class TrustAllDelegate : NSObject(), NSURLSessionDelegateProtocol {
        override fun URLSession(
            session: NSURLSession,
            didReceiveChallenge: NSURLAuthenticationChallenge,
            completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit,
        ) {
            val protectionSpace = didReceiveChallenge.protectionSpace
            if (protectionSpace.authenticationMethod == NSURLAuthenticationMethodServerTrust) {
                val trust = protectionSpace.serverTrust
                if (trust != null) {
                    completionHandler(NSURLSessionAuthChallengeUseCredential, NSURLCredential.credentialForTrust(trust))
                    return
                }
            }
            completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
        }
    }

    private val trustAllDelegate = TrustAllDelegate()

    actual fun setCustomProxy(raw: String) {
        lock.withLock {
            customProxySpec = raw.trim()
        }
    }

    actual fun cancelAll() {
        val snapshot = lock.withLock {
            activeTasks.toList().also { activeTasks.clear() }
        }
        snapshot.forEach { it.cancel() }
    }

    private fun parseProxy(spec: String): Pair<String, Int>? {
        if (spec.isBlank()) return null
        val cleaned = spec.removePrefix("http://").removePrefix("https://").substringBefore("/")
        val colon = cleaned.lastIndexOf(':')
        if (colon <= 0 || colon >= cleaned.length - 1) return null
        val host = cleaned.substring(0, colon)
        val port = cleaned.substring(colon + 1).toIntOrNull() ?: return null
        return host to port
    }

    private fun createSession(timeoutMs: Int, ignoreTls: Boolean): NSURLSession {
        val cfg = NSURLSessionConfiguration.ephemeralSessionConfiguration
        val secs = timeoutMs.coerceIn(1000, 120000) / 1000.0
        cfg.timeoutIntervalForRequest = secs
        cfg.timeoutIntervalForResource = secs * 1.5
        val proxySpec = lock.withLock { customProxySpec }
        parseProxy(proxySpec)?.let { (host, port) ->
            cfg.connectionProxyDictionary = mapOf<Any?, Any?>(
                "HTTPEnable" to 1,
                "HTTPProxy" to host,
                "HTTPPort" to port,
                "HTTPSEnable" to 1,
                "HTTPSProxy" to host,
                "HTTPSPort" to port,
            )
        }
        return if (ignoreTls) {
            NSURLSession.sessionWithConfiguration(cfg, delegate = trustAllDelegate, delegateQueue = null)
        } else {
            NSURLSession.sessionWithConfiguration(cfg)
        }
    }

    private fun executeRequest(
        request: NSMutableURLRequest,
        timeoutMs: Int,
        maxBodyBytes: Int,
        ignoreTls: Boolean,
    ): HttpResponse {
        val mark = TimeSource.Monotonic.markNow()
        val session = createSession(timeoutMs, ignoreTls)
        val sem = dispatch_semaphore_create(0)

        var resultData: NSData? = null
        var resultResp: NSHTTPURLResponse? = null
        var resultErr: NSError? = null

        var taskRef: NSURLSessionDataTask? = null
        val task = session.dataTaskWithRequest(request) { data, response, error ->
            resultData = data
            resultResp = response as? NSHTTPURLResponse
            resultErr = error
            taskRef?.let { t -> lock.withLock { activeTasks.remove(t) } }
            dispatch_semaphore_signal(sem)
        }
        taskRef = task
        lock.withLock { activeTasks.add(task) }
        task.resume()

        dispatch_semaphore_wait(sem, DISPATCH_TIME_FOREVER)
        session.finishTasksAndInvalidate()

        val err = resultErr
        if (err != null) {
            throw IllegalStateException(err.localizedDescription)
        }
        val httpResp = resultResp ?: throw IllegalStateException("Non-HTTP response")
        val lat = mark.elapsedNow().inWholeMilliseconds.coerceAtLeast(1L)
        val headers = httpResp.allHeaderFields
        val ct = (headers["Content-Type"] ?: headers["content-type"])?.toString() ?: ""
        val rawBytes = resultData?.toByteArray() ?: ByteArray(0)
        val bodyStr = if (rawBytes.size > maxBodyBytes) {
            rawBytes.copyOf(maxBodyBytes).decodeToString()
        } else {
            rawBytes.decodeToString()
        }
        return HttpResponse(httpResp.statusCode.toInt(), bodyStr, ct, lat)
    }

    actual fun fetch(
        url: String,
        accept: String,
        referer: String?,
        timeoutMs: Int,
        maxBodyBytes: Int,
        ignoreTlsErrors: Boolean,
    ): HttpResponse {
        val nsUrl = NSURL.URLWithString(url) ?: throw IllegalArgumentException("Invalid URL: $url")
        val req = NSMutableURLRequest(
            uRL = nsUrl,
            cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
            timeoutInterval = timeoutMs.coerceIn(1000, 120000) / 1000.0
        )
        req.setHTTPMethod("GET")
        req.setValue(HttpClient.CHROME_UA, forHTTPHeaderField = "User-Agent")
        req.setValue(accept, forHTTPHeaderField = "Accept")
        if (!referer.isNullOrBlank()) {
            req.setValue(referer, forHTTPHeaderField = "Referer")
        }
        return executeRequest(req, timeoutMs, maxBodyBytes, ignoreTlsErrors)
    }

    actual fun headOrRangeStatus(url: String, referer: String?, timeoutMs: Int): Int {
        return try {
            val nsUrl = NSURL.URLWithString(url) ?: return 0
            val req = NSMutableURLRequest(
                uRL = nsUrl,
                cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
                timeoutInterval = timeoutMs.coerceIn(1000, 120000) / 1000.0
            )
            req.setHTTPMethod("GET")
            req.setValue(HttpClient.CHROME_UA, forHTTPHeaderField = "User-Agent")
            req.setValue("bytes=0-1023", forHTTPHeaderField = "Range")
            if (!referer.isNullOrBlank()) {
                req.setValue(referer, forHTTPHeaderField = "Referer")
            }
            executeRequest(req, timeoutMs, maxBodyBytes = 2048, ignoreTls = true).status
        } catch (_: Exception) {
            0
        }
    }

    actual fun postJson(
        url: String,
        jsonBody: String,
        bearerToken: String?,
        timeoutMs: Int,
    ): HttpResponse {
        val nsUrl = NSURL.URLWithString(url) ?: throw IllegalArgumentException("Invalid URL: $url")
        val req = NSMutableURLRequest(
            uRL = nsUrl,
            cachePolicy = NSURLRequestReloadIgnoringLocalCacheData,
            timeoutInterval = timeoutMs.coerceIn(1000, 120000) / 1000.0
        )
        req.setHTTPMethod("POST")
        req.setValue(HttpClient.CHROME_UA, forHTTPHeaderField = "User-Agent")
        req.setValue("application/json", forHTTPHeaderField = "Accept")
        req.setValue("application/json; charset=utf-8", forHTTPHeaderField = "Content-Type")
        if (!bearerToken.isNullOrBlank()) {
            req.setValue("Bearer $bearerToken", forHTTPHeaderField = "Authorization")
        }
        req.setHTTPBody(jsonBody.encodeToByteArray().toNSData())
        return executeRequest(req, timeoutMs, maxBodyBytes = 4 * 1024 * 1024, ignoreTls = false)
    }
}
