package com.hghubx.studio.core

import com.hghubx.studio.model.AiProvider
import com.hghubx.studio.model.Lang
import com.hghubx.studio.platform.JSONArray
import com.hghubx.studio.platform.JSONObject
import com.hghubx.studio.platform.AtomicBoolean

data class AiBuildOptions(
    val url: String,
    val backupUrlsCsv: String = "",
    val customName: String = "",
    val author: String = "HGhubX Android Studio",
    val version: String = "1.0.0",
    val modeOverride: String = "auto",
    val provider: AiProvider = AiProvider.POLLINATIONS,
    val apiKey: String = "",
    val customEndpoint: String = "",
    val customModel: String = "",
    val timeoutMs: Int = 45000,
    val cancelFlag: AtomicBoolean? = null,
)

data class ResolvedAiConfig(val endpoint: String, val model: String, val bearer: String?)

object AiBuilder {
    const val OFFICIAL_CHECKLIST_URL = "https://github.com/zxsos/HGhubX/blob/main/docs/source-plugins/checklist.md"

    fun buildOfficialAiPrompt(rawUrl: String, lang: Lang): String {
        val trimmed = rawUrl.trim()
        return when (lang) {
            Lang.ZH_CN -> {
                val target = trimmed.ifEmpty { "[这里替换成目标网址]" }
                "请为 $target 制作或修复可直接导入 HGhubX 的 v1 单文件视频源 JSON。请先联网阅读 GitHub 仓库 zxsos/HGhubX 的 docs/source-plugins/checklist.md，严格按其中的快速执行卡与分流路标交付。"
            }
            Lang.ZH_TW -> {
                val target = trimmed.ifEmpty { "[這裡替換成目標網址]" }
                "請為 $target 製作或修復可直接匯入 HGhubX 的 v1 單檔案影片源 JSON。請先連網閱讀 GitHub 倉庫 zxsos/HGhubX 的 docs/source-plugins/checklist.md，嚴格依其中的快速執行卡與分流路標交付。"
            }
            Lang.EN -> {
                val target = trimmed.ifEmpty { "[REPLACE_WITH_TARGET_URL]" }
                "Please build or repair a ready-to-import HGhubX v1 single-file video source JSON for $target. First fetch and read docs/source-plugins/checklist.md from GitHub repo zxsos/HGhubX, and strictly follow its quick execution card and routing checklist."
            }
        }
    }

    fun extractCodeOrJsonFromAiReply(raw: String): String {
        var s = HghubxCrypto.trimUtf8BomAndSpace(raw)
        if (s.startsWith("```")) {
            val nl = s.indexOf('\n')
            s = if (nl >= 0) s.substring(nl + 1) else s.substring(3)
            val endFence = s.lastIndexOf("```")
            if (endFence >= 0) s = s.substring(0, endFence)
        }
        return s.trim()
    }

    fun resolveCustomAiConfig(opts: AiBuildOptions): ResolvedAiConfig {
        val customEp = opts.customEndpoint.trim()
        val customMod = opts.customModel.trim()
        val rawKey = opts.apiKey.trim()

        var endpoint = if (opts.provider == AiProvider.CUSTOM && customEp.startsWith("http")) customEp else opts.provider.defaultEndpoint
        var model = if (opts.provider == AiProvider.CUSTOM && customMod.isNotEmpty()) customMod else opts.provider.defaultModel
        var key = rawKey

        if (opts.provider == AiProvider.CUSTOM && rawKey.startsWith("http") && rawKey.contains('|')) {
            val parts = rawKey.split('|')
            if (parts.isNotEmpty() && parts[0].trim().startsWith("http")) endpoint = parts[0].trim()
            if (parts.size == 2) {
                key = parts[1].trim()
            } else if (parts.size >= 3) {
                if (parts[1].trim().isNotEmpty()) model = parts[1].trim()
                key = parts.drop(2).joinToString("|").trim()
            }
        }
        return ResolvedAiConfig(endpoint, model, key.ifEmpty { null })
    }

    private fun fallbackWithNote(opts: AiBuildOptions, ks: KeyStore, reason: String): BuildResult {
        val base = SiteBuilder.buildWebsitePlugin(
            BuildOptions(
                url = opts.url,
                backupUrlsCsv = opts.backupUrlsCsv,
                customName = opts.customName,
                author = opts.author,
                version = opts.version,
                modeOverride = opts.modeOverride,
                timeoutMs = 12000,
                cancelFlag = opts.cancelFlag,
            ),
            ks
        )
        return base.copy(summaryLog = "[AI 回退内置探针] $reason\n${base.summaryLog}")
    }

    fun buildWebsiteWithAi(opts: AiBuildOptions, ks: KeyStore): BuildResult {
        val trimmedUrl = opts.url.trim()
        if (trimmedUrl.length < 4) throw IllegalArgumentException("Invalid URL")
        val fullUrl = if (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) trimmedUrl else "https://$trimmedUrl"
        val origin = HghubxCrypto.normalizeHttpsOrigin(fullUrl)
        val host = HghubxCrypto.extractHost(origin)
        val baseDom = HghubxCrypto.extractBaseDomain(host)

        if (SiteBuilder.isYouTubeHost(host)) {
            return SiteBuilder.buildYouTubePlugin(
                BuildOptions(
                    url = opts.url,
                    backupUrlsCsv = opts.backupUrlsCsv,
                    customName = opts.customName,
                    author = opts.author,
                    version = opts.version,
                    modeOverride = opts.modeOverride,
                    timeoutMs = opts.timeoutMs,
                    cancelFlag = opts.cancelFlag,
                ),
                ks
            )
        }

        var pageTitle: String? = null
        var excerpt = ""
        var htmlStatus = 0
        var latencyMs = 0L

        runCatching {
            val res = HttpClient.fetch(fullUrl, accept = "text/html,application/xhtml+xml,application/json,*/*;q=0.8", timeoutMs = 10000, maxBodyBytes = 64 * 1024)
            htmlStatus = res.status
            latencyMs = res.latencyMs
            if (res.status in 200..399 && res.body.isNotEmpty()) {
                pageTitle = SiteBuilder.extractHtmlTitle(res.body)
                excerpt = HghubxCrypto.truncateUtf8Runes(res.body, 900)
            }
        }

        val userPrompt = "Target URL: $fullUrl\nOrigin: $origin\nPlease write ONLY valid QuickJS ES5/ES6 module code (`module.exports = { home, category, search, detail, playback, discoverMirrors, probeLine }`) for an HGhubX v1 video source plugin using `host.fetch({ url, method, headers, timeoutMs })`. No markdown fences, no explanation.\nHTML/API Excerpt:\n${excerpt.ifEmpty { "(empty or WAF-gated homepage)" }}"
        val cfg = resolveCustomAiConfig(opts)

        val reqBody = JSONObject()
            .put("model", cfg.model)
            .put("temperature", 0.2)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", "You are an HGhubX v1 QuickJS plugin generator. Return ONLY raw JavaScript starting with `const BASE_ORIGIN` or `module.exports =` implementing `home`, `category`, `search`, `detail`, `playback`, `discoverMirrors`, `probeLine` via `host.fetch`. Never wrap output in markdown fences.")
                    )
                    .put(JSONObject().put("role", "user").put("content", userPrompt))
            )
            .toString()

        val aiRes = try {
            HttpClient.postJson(cfg.endpoint, reqBody, cfg.bearer, opts.timeoutMs)
        } catch (e: Exception) {
            return fallbackWithNote(opts, ks, e::class.simpleName ?: "Error")
        }

        if (aiRes.status !in 200..299) {
            return fallbackWithNote(opts, ks, "AI HTTP ${aiRes.status}")
        }

        val aiRaw = runCatching {
            val root = JSONObject(HghubxCrypto.trimUtf8BomAndSpace(aiRes.body))
            root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content", "")
        }.getOrNull() ?: return fallbackWithNote(opts, ks, "AI 响应缺少 choices[0].message.content")

        val cleaned = extractCodeOrJsonFromAiReply(aiRaw)
        if (cleaned.length < 40) return fallbackWithNote(opts, ks, "AI 输出过短")

        val id = SiteBuilder.sanitizeSourceId("ai", host)
        val dispName = opts.customName.trim().ifEmpty {
            pageTitle?.let { "$it [AI]" } ?: "$baseDom ($host) [AI]"
        }
        val netMode = if (opts.modeOverride.equals("browser", ignoreCase = true)) "browser" else "http"

        if (cleaned.startsWith("{") && cleaned.contains("\"manifest\"") && cleaned.contains("\"code\"")) {
            val resigned = runCatching { HghubxCrypto.reSignPackageObject(JSONObject(cleaned), ks) }.getOrNull()
            if (resigned != null) {
                val vr = HghubxCrypto.verifyPackageJson(resigned)
                if (vr.validSchema && vr.signatureOk) {
                    val share = HghubxCrypto.encodePrefixedShare("hghubx-src://", resigned)
                    val summaryLog = "[AI 生成成功] Engine=${opts.provider.code} (${cfg.model}) | HTTP=$htmlStatus | AI耗时=${aiRes.latencyMs}ms | Ed25519重签通过\n"
                    return BuildResult(
                        SiteKind.HTML_VIDEO, id, dispName, origin, fullUrl, netMode, "landscape",
                        if (latencyMs > 0) latencyMs else aiRes.latencyMs, 1, 2, htmlStatus, resigned, share, summaryLog
                    )
                }
            }
        }

        if (!cleaned.contains("module.exports")) {
            return fallbackWithNote(opts, ks, "AI 未返回有效 module.exports 脚本")
        }

        val origins = ArrayList<String>().apply { add(origin) }
        opts.backupUrlsCsv.split(',', ';', '\r', '\n', ' ').forEach { tok ->
            val t = tok.trim()
            if (t.length >= 4) {
                val mo = HghubxCrypto.normalizeHttpsOrigin(t)
                if (origins.none { it.equals(mo, ignoreCase = true) }) origins.add(mo)
            }
        }
        val mediaOrigins = ArrayList<String>()
        SiteBuilder.appendWildcardMediaIfValid(mediaOrigins, origin)
        Regex("""https://[A-Za-z0-9.-]+\.[A-Za-z]{2,}""").findAll(cleaned).forEach { m ->
            SiteBuilder.appendWildcardMediaIfValid(mediaOrigins, m.value)
        }
        val channels = listOf(Channel("latest", "最新更新"), Channel("hot", "热门推荐"))
        val shortcuts = listOf(Shortcut("latest", "最新更新", "film"), Shortcut("hot", "热门推荐", "flame"))

        val pkgJson = HghubxCrypto.buildSignedPackageJson(
            PackageSpec(
                id = id,
                name = dispName,
                version = opts.version,
                author = opts.author,
                description = "由 HGhubX Android Studio + 免费 AI 自动探测网站结构并生成，内置 Ed25519 签名",
                networkMode = netMode,
                origins = origins,
                mediaOrigins = mediaOrigins,
                imageHosts = listOf(origin),
                imageReferer = "$origin/",
                imageUa = HttpClient.CHROME_UA,
                coverAspect = "landscape",
                channels = channels,
                shortcuts = shortcuts,
                capLines = origins.size > 1,
                code = cleaned,
            ),
            ks
        )
        val share = HghubxCrypto.encodePrefixedShare("hghubx-src://", pkgJson)
        val summaryLog = "[AI 生成成功] Engine=${opts.provider.code} (${cfg.model}) | 主站HTTP=$htmlStatus | AI耗时=${aiRes.latencyMs}ms | 脚本=${cleaned.length}字符 | Ed25519签名=${ks.pubB64}\n"
        return BuildResult(
            SiteKind.HTML_VIDEO, id, dispName, origin, fullUrl, netMode, "landscape",
            if (latencyMs > 0) latencyMs else aiRes.latencyMs, if (htmlStatus in 200..399) 1 else 0,
            channels.size, htmlStatus, pkgJson, share, summaryLog
        )
    }
}
