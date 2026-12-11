package com.hghubx.studio.core

import com.hghubx.studio.model.I18n
import com.hghubx.studio.model.Lang
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.hghubx.studio.platform.JSONObject
import com.hghubx.studio.platform.AtomicBoolean
import com.hghubx.studio.platform.AtomicInteger

enum class HealthStatus {
    HEALTHY,
    BROWSER_REQUIRED,
    BLOCKED_OR_CF,
    BAD_COVER,
    DEAD,
    CANCELLED;

    fun label(lang: Lang): String {
        val s = I18n.get(lang)
        return when (this) {
            HEALTHY -> s.stHealthy
            BROWSER_REQUIRED -> s.stBrowser
            BLOCKED_OR_CF -> s.stCf
            BAD_COVER -> s.stBadCover
            DEAD -> s.stDead
            CANCELLED -> s.stCancelled
        }
    }
}

data class SourceMeta(
    val index: Int,
    val id: String,
    val name: String,
    val host: String,
    val primaryOrigin: String,
    val allOrigins: List<String>,
    val apiUrl: String?,
    val networkMode: String,
    val hasSignature: Boolean,
    val sigPublicKey: String,
    val isMacCms: Boolean,
    val rawPkgJson: String,
)

data class CheckEntry(
    val index: Int,
    val id: String,
    val name: String,
    val host: String,
    val status: HealthStatus,
    val httpStatus: Int,
    val coverHttp: Int,
    val latencyMs: Long,
    val itemCount: Int,
    val bestOrigin: String,
    val detail: String,
)

data class CheckSummary(
    val sources: List<SourceMeta>,
    val results: List<CheckEntry>,
    val healthyCount: Int,
    val browserCount: Int,
    val cfCount: Int,
    val deadCount: Int,
    val cancelled: Boolean,
)

object Checker {
    private val API_URL_PATTERNS = listOf(
        Regex("""const\s+API_URL\s*=\s*"(https?://[^"]+)""""),
        Regex("""API_URL\s*=\s*"(https?://[^"]+)""""),
        Regex("""const\s+API_BASE\s*=\s*"(https?://[^"]+)""""),
        Regex("""["'`](https?://[^"'`\s?]+/api\.php/provide/vod[^"'`\s?]*)["'`?]"""),
    )

    fun extractMacCmsApiUrl(code: String): String? {
        for (re in API_URL_PATTERNS) {
            val m = re.find(code)
            if (m != null) {
                val u = m.groupValues[1]
                if (u.startsWith("http://") || u.startsWith("https://")) return u
            }
        }
        return null
    }

    fun loadSourcesFromJson(decodedJson: String): List<SourceMeta> {
        val root = JSONObject(HghubxCrypto.trimUtf8BomAndSpace(decodedJson))
        val out = ArrayList<SourceMeta>()
        val arr = root.optJSONArray("sources")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                parseOneSource(item, out.size)?.let { out.add(it) }
            }
        } else if (root.optJSONObject("manifest") != null) {
            parseOneSource(root, 0)?.let { out.add(it) }
        } else {
            throw IllegalArgumentException("Unsupported JSON format")
        }
        return out
    }

    private fun parseOneSource(obj: JSONObject, idx: Int): SourceMeta? {
        val m = obj.optJSONObject("manifest") ?: return null
        val id = m.optString("id", "").ifEmpty { return null }
        val name = m.optString("name", id).ifEmpty { id }
        val author = m.optString("author", "")
        val code = obj.optString("code", "")
        val net = m.optJSONObject("network")
        val mode = net?.optString("mode", "http")?.ifEmpty { "http" } ?: "http"

        val origins = ArrayList<String>()
        val origArr = net?.optJSONArray("origins")
        if (origArr != null) {
            for (i in 0 until origArr.length()) {
                val s = origArr.optString(i, "").trimEnd('/')
                if (s.isNotEmpty()) origins.add(s)
            }
        }
        val primaryOrigin = origins.firstOrNull() ?: ""
        val host = if (primaryOrigin.isNotEmpty()) HghubxCrypto.extractHost(primaryOrigin) else id
        val sigObj = obj.optJSONObject("signature")
        val sigPk = sigObj?.optString("publicKey", "") ?: ""
        val apiUrl = extractMacCmsApiUrl(code)
        val isMac = apiUrl != null || id.startsWith("maccms.") || author == "MacCMS Subscription"

        return SourceMeta(
            index = idx,
            id = id,
            name = name,
            host = host,
            primaryOrigin = primaryOrigin,
            allOrigins = origins,
            apiUrl = apiUrl,
            networkMode = mode,
            hasSignature = sigObj != null,
            sigPublicKey = sigPk,
            isMacCms = isMac,
            rawPkgJson = obj.toString(),
        )
    }

    private fun isCfBody(status: Int, body: String): Boolean {
        if (status == 403 || status == 503 || status == 429) {
            return body.contains("Just a moment") ||
                body.contains("cf-browser-verification") ||
                body.contains("challenges.cloudflare.com") ||
                body.contains("Attention Required")
        }
        return false
    }

    private fun extractApiPathSuffix(apiUrl: String): String {
        val sch = apiUrl.indexOf("://")
        if (sch >= 0) {
            val slash = apiUrl.indexOf('/', sch + 3)
            if (slash >= 0) return apiUrl.substring(slash)
        }
        return "/api.php/provide/vod/"
    }

    private fun probeOneMacCmsUrl(
        src: SourceMeta,
        apiUrl: String,
        originForReferer: String,
        timeoutMs: Int,
        cancelFlag: AtomicBoolean,
    ): CheckEntry {
        if (cancelFlag.get()) {
            return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.CANCELLED, 0, 0, 0, 0, originForReferer, "用户取消")
        }
        val sep = if (apiUrl.contains('?')) "&" else "?"
        val probeUrl = "$apiUrl${sep}ac=videolist&pg=1"
        return try {
            val res = HttpClient.fetch(
                url = probeUrl,
                accept = "application/json, text/plain, */*",
                timeoutMs = timeoutMs,
                maxBodyBytes = 2 * 1024 * 1024,
                ignoreTlsErrors = true,
            )
            if (isCfBody(res.status, res.body)) {
                return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.BLOCKED_OR_CF, res.status, 0, res.latencyMs, 0, originForReferer, "CF/WAF 拦截 (HTTP ${res.status})")
            }
            if (res.status in 200..299) {
                val trimmed = HghubxCrypto.trimUtf8BomAndSpace(res.body)
                val parsed = runCatching { JSONObject(trimmed) }.getOrNull()
                val arr = parsed?.optJSONArray("list")
                if (arr != null && arr.length() > 0) {
                    var coverHttp = 200
                    val firstObj = arr.optJSONObject(0)
                    val pic = firstObj?.optString("vod_pic", "") ?: ""
                    if (pic.startsWith("http")) {
                        coverHttp = HttpClient.headOrRangeStatus(pic, originForReferer, 5000)
                    }
                    val st = if (coverHttp == 0 || coverHttp >= 400) HealthStatus.BAD_COVER else HealthStatus.HEALTHY
                    return CheckEntry(src.index, src.id, src.name, src.host, st, res.status, coverHttp, res.latencyMs, arr.length(), originForReferer, "MacCMS 正常 (${arr.length()}条视频, 封面HTTP $coverHttp)")
                }
                return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.DEAD, res.status, 0, res.latencyMs, 0, originForReferer, "API 返回非有效视频 JSON")
            }
            CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.DEAD, res.status, 0, res.latencyMs, 0, originForReferer, "MacCMS 接口 HTTP ${res.status}")
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (cancelFlag.get()) {
                CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.CANCELLED, 0, 0, 0, 0, originForReferer, "用户取消")
            } else {
                CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.DEAD, 0, 0, 0, 0, originForReferer, e.javaClass.simpleName)
            }
        }
    }

    private fun probeSingleSource(src: SourceMeta, timeoutMs: Int, cancelFlag: AtomicBoolean): CheckEntry {
        if (cancelFlag.get()) {
            return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.CANCELLED, 0, 0, 0, 0, src.primaryOrigin, "用户取消")
        }

        if (src.networkMode.equals("browser", ignoreCase = true)) {
            var lat = 0L
            var st = 0
            if (src.primaryOrigin.isNotEmpty()) {
                runCatching {
                    val res = HttpClient.fetch(src.primaryOrigin, timeoutMs = minOf(timeoutMs, 8000), maxBodyBytes = 4096)
                    lat = res.latencyMs
                    st = res.status
                }
            }
            return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.BROWSER_REQUIRED, st, 0, lat, 0, src.primaryOrigin, "需端内 WebView 渲染 (HTTP $st)")
        }

        if (src.apiUrl != null) {
            val primaryRes = probeOneMacCmsUrl(src, src.apiUrl, src.primaryOrigin, timeoutMs, cancelFlag)
            if (primaryRes.status == HealthStatus.HEALTHY || primaryRes.status == HealthStatus.CANCELLED) return primaryRes

            if (src.allOrigins.size > 1) {
                val suffix = extractApiPathSuffix(src.apiUrl)
                for (backupOrig in src.allOrigins.drop(1)) {
                    if (cancelFlag.get()) break
                    val altApi = "$backupOrig$suffix"
                    val altRes = probeOneMacCmsUrl(src, altApi, backupOrig, timeoutMs, cancelFlag)
                    if (altRes.status == HealthStatus.HEALTHY) return altRes
                }
            }
            return primaryRes
        }

        var lastErr = "连接失败"
        var lastHttp = 0
        var lastLat = 0L
        var sawCf = false

        for (orig in src.allOrigins) {
            if (cancelFlag.get()) {
                return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.CANCELLED, 0, 0, 0, 0, src.primaryOrigin, "用户取消")
            }
            try {
                val res = HttpClient.fetch(orig, accept = "text/html,application/json,*/*;q=0.8", timeoutMs = timeoutMs, maxBodyBytes = 256 * 1024)
                lastHttp = res.status
                lastLat = res.latencyMs
                if (isCfBody(res.status, res.body)) {
                    sawCf = true
                    lastErr = "CF/WAF 拦截"
                    continue
                }
                if (res.status in 200..399 && res.body.length >= 64) {
                    return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.HEALTHY, res.status, 200, res.latencyMs, 1, orig, "站点连通正常 (HTTP ${res.status}, ${res.body.length}B)")
                }
                if (res.status == 404 || res.status == 401 || res.status == 405) {
                    if (res.contentType.contains("json", ignoreCase = true) || orig.contains("api", ignoreCase = true)) {
                        return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.HEALTHY, res.status, 200, res.latencyMs, 1, orig, "API 网关在线 (HTTP ${res.status})")
                    }
                }
                lastErr = "HTTP 异常状态"
            } catch (e: Exception) {
                if (cancelFlag.get()) {
                    return CheckEntry(src.index, src.id, src.name, src.host, HealthStatus.CANCELLED, 0, 0, 0, 0, src.primaryOrigin, "用户取消")
                }
                lastErr = e.javaClass.simpleName
            }
        }

        return CheckEntry(
            src.index, src.id, src.name, src.host,
            if (sawCf) HealthStatus.BLOCKED_OR_CF else HealthStatus.DEAD,
            lastHttp, 0, lastLat, 0, src.primaryOrigin, "$lastErr (HTTP $lastHttp)"
        )
    }

    suspend fun checkAllSources(
        inputSpec: String,
        concurrency: Int = 8,
        timeoutMs: Int = 10000,
        cancelFlag: AtomicBoolean,
        onProgress: (done: Int, total: Int, entry: CheckEntry) -> Unit,
    ): CheckSummary = coroutineScope {
        val decoded = HghubxCrypto.loadInputTextOrUrl(inputSpec, timeoutMs)
        val sources = loadSourcesFromJson(decoded)
        val total = sources.size
        val doneCounter = AtomicInteger(0)
        val sem = Semaphore(concurrency.coerceIn(1, 24))
        val clampedTimeout = timeoutMs.coerceIn(1000, 120000)

        val deferred = sources.map { src ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val entry = probeSingleSource(src, clampedTimeout, cancelFlag)
                    val done = doneCounter.incrementAndGet()
                    onProgress(done, total, entry)
                    entry
                }
            }
        }
        val results = deferred.awaitAll()
        var healthy = 0
        var browser = 0
        var cf = 0
        var dead = 0
        for (r in results) {
            when (r.status) {
                HealthStatus.HEALTHY -> healthy++
                HealthStatus.BROWSER_REQUIRED -> browser++
                HealthStatus.BLOCKED_OR_CF -> cf++
                HealthStatus.BAD_COVER, HealthStatus.DEAD -> dead++
                HealthStatus.CANCELLED -> {}
            }
        }
        CheckSummary(sources, results, healthy, browser, cf, dead, cancelFlag.get())
    }
}
