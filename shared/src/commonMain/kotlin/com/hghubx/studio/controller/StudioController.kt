package com.hghubx.studio.controller

import com.hghubx.studio.core.AiBuildOptions
import com.hghubx.studio.core.AiBuilder
import com.hghubx.studio.core.BuildOptions
import com.hghubx.studio.core.CheckEntry
import com.hghubx.studio.core.CheckSummary
import com.hghubx.studio.core.Checker
import com.hghubx.studio.core.HealOptions
import com.hghubx.studio.core.Healer
import com.hghubx.studio.core.HealthStatus
import com.hghubx.studio.core.HghubxCrypto
import com.hghubx.studio.core.HttpClient
import com.hghubx.studio.core.KeyStore
import com.hghubx.studio.core.SiteBuilder
import com.hghubx.studio.model.AiProvider
import com.hghubx.studio.model.FilterMode
import com.hghubx.studio.model.I18n
import com.hghubx.studio.model.Lang
import com.hghubx.studio.model.ThemeMode
import com.hghubx.studio.platform.AtomicBoolean
import com.hghubx.studio.platform.PlatformFile
import com.hghubx.studio.platform.PlatformLock
import com.hghubx.studio.platform.ioDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StudioUiState(
    val lang: Lang = Lang.fromSystemLocale(),
    val theme: ThemeMode = ThemeMode.DARK,
    val inputSource: String = "https://www.youtube.com",
    val proxy: String = "",
    val autoHeal: Boolean = true,
    val siteUrl: String = "https://www.youtube.com",
    val aiProvider: AiProvider = AiProvider.POLLINATIONS,
    val aiKey: String = "",
    val busy: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val statsText: String = "",
    val filterMode: FilterMode = FilterMode.ALL,
    val allRows: List<CheckEntry> = emptyList(),
    val logs: String = "",
    val lastShareCode: String? = null,
    val lastShareFile: PlatformFile? = null,
) {
    val visibleRows: List<CheckEntry>
        get() = allRows.filter { r ->
            when (filterMode) {
                FilterMode.ALL -> true
                FilterMode.HEALTHY -> r.status == HealthStatus.HEALTHY
                FilterMode.DEAD -> r.status == HealthStatus.DEAD || r.status == HealthStatus.BAD_COVER
                FilterMode.BROWSER -> r.status == HealthStatus.BROWSER_REQUIRED
                FilterMode.CF -> r.status == HealthStatus.BLOCKED_OR_CF
            }
        }
}

class StudioController(
    val platform: StudioPlatform,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val ownsScope: Boolean = true,
) {
    private val filesRoot: PlatformFile = platform.filesRoot.also { it.mkdirs() }
    private val keyFile = PlatformFile(filesRoot, "hghubx-studio-ed25519.key")
    val healedDir = PlatformFile(filesRoot, "healed-output")
    val pluginsDir = PlatformFile(filesRoot, "output-plugins")
    private var keyStore: KeyStore = KeyStore.loadOrCreate(keyFile)

    private val cancelFlag = AtomicBoolean(false)
    private val rowsLock = PlatformLock()
    private var activeJob: Job? = null
    private var lastSummary: CheckSummary? = null

    private val _uiState = MutableStateFlow(initInitialState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private fun initInitialState(): StudioUiState {
        val prefs = runCatching { platform.loadPrefs() }.getOrDefault(emptyMap())
        val lang = Lang.fromCode(prefs["lang"]) ?: Lang.fromSystemLocale()
        val theme = ThemeMode.fromCode(prefs["theme"]) ?: ThemeMode.DARK
        val input = prefs["input"] ?: "https://www.youtube.com"
        val proxy = prefs["proxy"] ?: ""
        val autoHeal = prefs["auto_heal"]?.toBooleanStrictOrNull() ?: true
        val siteUrl = prefs["site_url"] ?: "https://www.youtube.com"
        val aiProv = AiProvider.fromCode(prefs["ai_provider"]) ?: AiProvider.POLLINATIONS
        val aiKey = prefs["ai_key"] ?: ""
        if (proxy.isNotBlank()) HttpClient.setCustomProxy(proxy)

        val s = I18n.get(lang)
        val readyLog = buildString {
            append(s.logReadyFor(platform.platformName))
            if (platform.isDesktop) {
                append("Output Dir: ${filesRoot.absolutePath}\n")
            }
        }
        return StudioUiState(
            lang = lang,
            theme = theme,
            inputSource = input,
            proxy = proxy,
            autoHeal = autoHeal,
            siteUrl = siteUrl,
            aiProvider = aiProv,
            aiKey = aiKey,
            statsText = s.statsReadyFor(platform.isDesktop),
            logs = readyLog,
        )
    }

    private fun savePrefs() {
        val st = _uiState.value
        runCatching {
            platform.savePrefs(
                mapOf(
                    "lang" to st.lang.code,
                    "theme" to st.theme.code,
                    "input" to st.inputSource,
                    "proxy" to st.proxy,
                    "auto_heal" to st.autoHeal.toString(),
                    "site_url" to st.siteUrl,
                    "ai_provider" to st.aiProvider.code,
                    "ai_key" to st.aiKey,
                )
            )
        }
    }

    fun setLang(lang: Lang) {
        val s = I18n.get(lang)
        _uiState.update { cur ->
            val resetStats = if (!cur.busy && cur.allRows.isEmpty()) s.statsReadyFor(platform.isDesktop) else cur.statsText
            val resetLog = if (!cur.busy && cur.allRows.isEmpty()) {
                buildString {
                    append(s.logReadyFor(platform.platformName))
                    if (platform.isDesktop) append("Output Dir: ${filesRoot.absolutePath}\n")
                }
            } else cur.logs
            cur.copy(lang = lang, statsText = resetStats, logs = resetLog)
        }
        savePrefs()
    }

    fun toggleTheme() {
        _uiState.update { cur ->
            cur.copy(theme = if (cur.theme == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK)
        }
        savePrefs()
    }

    fun updateInputSource(v: String) {
        _uiState.update { it.copy(inputSource = v) }
    }

    fun updateProxy(v: String) {
        _uiState.update { it.copy(proxy = v) }
    }

    fun updateAutoHeal(v: Boolean) {
        _uiState.update { it.copy(autoHeal = v) }
        savePrefs()
    }

    fun updateSiteUrl(v: String) {
        _uiState.update { it.copy(siteUrl = v) }
    }

    fun updateAiProvider(p: AiProvider) {
        _uiState.update { it.copy(aiProvider = p) }
        savePrefs()
    }

    fun updateAiKey(v: String) {
        _uiState.update { it.copy(aiKey = v) }
    }

    fun setFilterMode(mode: FilterMode) {
        _uiState.update { it.copy(filterMode = mode) }
    }

    fun clearLogs() {
        _uiState.update { it.copy(logs = "") }
    }

    fun appendLog(line: String) {
        _uiState.update { cur ->
            val next = if (cur.logs.isEmpty()) "$line\n" else "${cur.logs}$line\n"
            cur.copy(logs = next)
        }
    }

    fun onRowTapped(entry: CheckEntry) {
        val target = lastSummary?.sources?.getOrNull(entry.index)?.let { src ->
            src.apiUrl?.takeIf { it.isNotEmpty() } ?: src.primaryOrigin.takeIf { it.isNotEmpty() }
        } ?: "https://${entry.host}"
        _uiState.update { it.copy(siteUrl = target) }
        val s = I18n.get(_uiState.value.lang)
        appendLog("${s.logRowLoaded} $target")
    }

    fun importPickedFile(file: PlatformFile) {
        scope.launch {
            val result = withContext(ioDispatcher) {
                runCatching {
                    val bytes = file.readBytes()
                    val decoded = HghubxCrypto.decodeShareOrJson(bytes.decodeToString())
                    val rep = HghubxCrypto.verifyAnyJsonLang(decoded, _uiState.value.lang)
                    file.absolutePath to rep.summaryText
                }
            }
            result.onSuccess { (path, summary) ->
                _uiState.update { it.copy(inputSource = path) }
                appendLog("[Import] $path\n$summary")
                savePrefs()
            }.onFailure { err ->
                appendLog("[Import Error] ${err.message}")
            }
        }
    }

    fun importPickedBytes(bytes: ByteArray) {
        scope.launch {
            val result = withContext(ioDispatcher) {
                runCatching {
                    filesRoot.mkdirs()
                    val importFile = PlatformFile(filesRoot, "imported-source.txt")
                    importFile.writeBytes(bytes)
                    val decoded = HghubxCrypto.decodeShareOrJson(bytes.decodeToString())
                    val rep = HghubxCrypto.verifyAnyJsonLang(decoded, _uiState.value.lang)
                    importFile.absolutePath to rep.summaryText
                }
            }
            result.onSuccess { (path, summary) ->
                _uiState.update { it.copy(inputSource = path) }
                appendLog("[Import] $path\n$summary")
                savePrefs()
            }.onFailure { err ->
                appendLog("[Import Error] ${err.message}")
            }
        }
    }

    fun verifyPickedFile(file: PlatformFile) {
        scope.launch {
            val text = withContext(ioDispatcher) {
                runCatching {
                    val raw = file.readText()
                    val decoded = HghubxCrypto.decodeShareOrJson(raw)
                    "[Verify] ${file.name}\n" + HghubxCrypto.verifyAnyJsonLang(decoded, _uiState.value.lang).summaryText
                }.getOrElse { "[Verify Error] ${it.message}" }
            }
            appendLog(text)
        }
    }

    fun verifyPickedBytes(bytes: ByteArray) {
        scope.launch {
            val text = withContext(ioDispatcher) {
                runCatching {
                    val raw = bytes.decodeToString()
                    val decoded = HghubxCrypto.decodeShareOrJson(raw)
                    HghubxCrypto.verifyAnyJsonLang(decoded, _uiState.value.lang).summaryText
                }.getOrElse { "[Verify Error] ${it.message}" }
            }
            appendLog(text)
        }
    }

    fun mergeStandalonePlugins() {
        if (_uiState.value.busy) return
        val s = I18n.get(_uiState.value.lang)
        scope.launch {
            val msg = withContext(ioDispatcher) {
                runCatching {
                    pluginsDir.mkdirs()
                    val outBundle = PlatformFile(pluginsDir, "hghubx-merged-bundle.json")
                    val count = Healer.mergeFolderToBundle(pluginsDir, outBundle)
                    _uiState.update { it.copy(lastShareFile = if (count > 0) outBundle else it.lastShareFile) }
                    "${s.logMergePrefix} $count -> ${outBundle.absolutePath} (+ .bundle.txt)"
                }.getOrElse { "${s.logMergeFail}: ${it.message}" }
            }
            appendLog(msg)
        }
    }

    fun startBatchCheckAndHeal() {
        val st = _uiState.value
        if (st.busy) return
        val s = I18n.get(st.lang)
        val input = st.inputSource.trim()
        if (input.isEmpty()) {
            appendLog(s.errEmptyInput)
            return
        }
        savePrefs()
        HttpClient.setCustomProxy(st.proxy)
        cancelFlag.set(false)
        _uiState.update {
            it.copy(busy = true, progressDone = 0, progressTotal = 0, allRows = emptyList())
        }
        appendLog(s.logStartCheck)

        activeJob = scope.launch(ioDispatcher) {
            try {
                var h = 0; var b = 0; var cf = 0; var d = 0
                val rows = ArrayList<CheckEntry>()
                val summary = Checker.checkAllSources(
                    inputSpec = input,
                    concurrency = 8,
                    timeoutMs = 10000,
                    cancelFlag = cancelFlag,
                    onProgress = { done, total, entry ->
                        rowsLock.withLock {
                            rows.add(entry)
                            when (entry.status) {
                                HealthStatus.HEALTHY -> h++
                                HealthStatus.BROWSER_REQUIRED -> b++
                                HealthStatus.BLOCKED_OR_CF -> cf++
                                HealthStatus.BAD_COVER,
                                HealthStatus.DEAD -> d++
                                HealthStatus.CANCELLED -> {}
                            }
                            val curS = I18n.get(_uiState.value.lang)
                            val stats = "${curS.lblProbing}: $done / $total | ${curS.lblHealthy}: $h | ${curS.lblWebview}: $b | ${curS.lblCf}: $cf | ${curS.lblDead}: $d"
                            _uiState.update { cur ->
                                cur.copy(progressDone = done, progressTotal = total, statsText = stats, allRows = rows.toList())
                            }
                        }
                    }
                )
                lastSummary = summary
                val s1 = I18n.get(_uiState.value.lang)
                val tag = if (summary.cancelled) s1.logStoppedTag else s1.logDoneTag
                val finalStats = "$tag | ${s1.lblTotal}: ${summary.results.size} | ${s1.lblHealthy}: ${summary.healthyCount} | ${s1.lblWebview}: ${summary.browserCount} | ${s1.lblCf}: ${summary.cfCount} | ${s1.lblDead}: ${summary.deadCount}"
                _uiState.update { it.copy(statsText = finalStats) }
                appendLog(finalStats)

                if (st.autoHeal && !cancelFlag.get()) {
                    appendLog(I18n.get(_uiState.value.lang).logStartHeal)
                    val hr = Healer.autoHealAndExport(
                        summary = summary,
                        opts = HealOptions(outDir = healedDir, maxReplacements = 6, timeoutMs = 10000, createZips = true, cancelFlag = cancelFlag),
                        ks = keyStore,
                        onLog = { msg -> appendLog(msg) }
                    )
                    val doneMsg = "[Done] Kept ${hr.healthyKept} (upgraded ${hr.upgradedMacCmsCount}) + WebView ${hr.webviewKept} + Revived ${hr.revivedCount} + Replaced ${hr.replacedCount} | Dropped ${hr.droppedDeadCount} | Standalone ${hr.standaloneExported}"
                    appendLog(doneMsg)
                    val outTarget = hr.zipFlagshipFile ?: hr.flagshipFile
                    appendLog("Output: ${outTarget.absolutePath}")
                    _uiState.update { it.copy(lastShareFile = outTarget) }
                }
            } catch (e: Exception) {
                appendLog("${I18n.get(_uiState.value.lang).logCheckErr}: ${e.message}")
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    fun startBuildSite() {
        val st = _uiState.value
        if (st.busy) return
        val s = I18n.get(st.lang)
        val url = st.siteUrl.trim()
        if (url.length < 4) {
            appendLog(s.errBadUrl)
            return
        }
        savePrefs()
        HttpClient.setCustomProxy(st.proxy)
        cancelFlag.set(false)
        val useAi = (st.aiProvider != AiProvider.LOCAL_PROBE)
        appendLog(if (useAi) s.msgAiBuilding else s.msgBuilding)
        _uiState.update { it.copy(busy = true) }

        activeJob = scope.launch(ioDispatcher) {
            try {
                val built = if (useAi) {
                    AiBuilder.buildWebsiteWithAi(
                        AiBuildOptions(
                            url = url,
                            provider = st.aiProvider,
                            apiKey = st.aiKey,
                            timeoutMs = 45000,
                            cancelFlag = cancelFlag,
                        ),
                        keyStore
                    )
                } else {
                    SiteBuilder.buildWebsitePlugin(
                        BuildOptions(url = url, timeoutMs = 12000, cancelFlag = cancelFlag),
                        keyStore
                    )
                }
                pluginsDir.mkdirs()
                val jsonFile = PlatformFile(pluginsDir, "${built.id}-v1.0.0.json")
                jsonFile.writeText("${built.packageJson}\n")
                PlatformFile(pluginsDir, "${built.id}-v1.0.0.json.share.txt").writeText("${built.shareCode}\n")

                val vr = HghubxCrypto.verifyPackageJson(built.packageJson)
                val preview = built.packageJson.take(700)
                appendLog(
                    "${built.summaryLog}ID: ${built.id} | Name: ${built.name} | Mode: ${built.networkMode} | Aspect: ${built.coverAspect} | Channels: ${built.channelCount}\n" +
                        "Verify: ${vr.message}\nSaved: ${jsonFile.absolutePath}\nJSON Preview (${built.packageJson.length}B): $preview"
                )
                _uiState.update { it.copy(lastShareCode = built.shareCode, lastShareFile = jsonFile) }
            } catch (e: Exception) {
                appendLog("${I18n.get(_uiState.value.lang).logBuildFail}: ${e.message}")
            } finally {
                _uiState.update { it.copy(busy = false) }
            }
        }
    }

    fun stopActiveJob() {
        if (!_uiState.value.busy) return
        cancelFlag.set(true)
        HttpClient.cancelAll()
        appendLog(I18n.get(_uiState.value.lang).msgStopReq)
    }

    fun copyShareCode() {
        val st = _uiState.value
        val s = I18n.get(st.lang)
        val sc = st.lastShareCode
        if (sc.isNullOrEmpty()) {
            appendLog(s.msgNeedBuild)
            return
        }
        platform.copyToClipboard("HGhubX Share", sc)
        appendLog(s.msgCopiedShare)
    }

    fun copyAiPrompt() {
        val st = _uiState.value
        val s = I18n.get(st.lang)
        val prompt = AiBuilder.buildOfficialAiPrompt(st.siteUrl, st.lang)
        platform.copyToClipboard("HGhubX AI Prompt", prompt)
        appendLog(s.msgCopiedPrompt)
    }

    fun shareLatestOutput() {
        val st = _uiState.value
        val s = I18n.get(st.lang)
        val file = st.lastShareFile?.takeIf { it.exists() }
            ?: PlatformFile(healedDir, "hghubx-flagship-healthy.zip").takeIf { it.exists() }
            ?: pluginsDir.listFiles { it.name.endsWith(".json") }.firstOrNull()
        if (file == null) {
            if (platform.isDesktop) {
                filesRoot.mkdirs()
                val note = runCatching { platform.openOrShareFile(filesRoot, s.lblShareChooser) }.getOrNull()
                if (!note.isNullOrBlank()) appendLog("${s.logOpenedOutput} $note")
                else appendLog(s.msgNoOutputYet)
            } else {
                appendLog(s.msgNoOutputYet)
            }
            return
        }
        runCatching {
            val note = platform.openOrShareFile(file, s.lblShareChooser)
            if (!note.isNullOrBlank()) {
                appendLog("${s.logOpenedOutput} $note")
            }
        }.onFailure { err ->
            appendLog("[Output Error] ${err.message}")
        }
    }

    fun close() {
        cancelFlag.set(true)
        activeJob?.cancel()
        HttpClient.cancelAll()
        if (ownsScope) {
            scope.cancel()
        }
    }
}
