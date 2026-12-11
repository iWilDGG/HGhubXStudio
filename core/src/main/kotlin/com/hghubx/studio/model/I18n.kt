package com.hghubx.studio.model

import java.util.Locale

const val APP_VERSION = "2.0.1"

enum class Lang(val code: String, val displayLabel: String) {
    ZH_CN("zh_cn", "简体中文"),
    ZH_TW("zh_tw", "繁體中文"),
    EN("en", "English");

    companion object {
        fun fromCode(raw: String?): Lang? = entries.firstOrNull { it.code.equals(raw, ignoreCase = true) }

        fun fromSystemLocale(): Lang {
            val loc = Locale.getDefault()
            if (loc.language.equals("zh", ignoreCase = true)) {
                val script = loc.script
                val country = loc.country
                return if (script.equals("Hant", ignoreCase = true) ||
                    country.equals("TW", ignoreCase = true) ||
                    country.equals("HK", ignoreCase = true) ||
                    country.equals("MO", ignoreCase = true)
                ) ZH_TW else ZH_CN
            }
            return EN
        }
    }
}

enum class ThemeMode(val code: String) {
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromCode(raw: String?): ThemeMode? = entries.firstOrNull { it.code.equals(raw, ignoreCase = true) }
    }
}

enum class AiProvider(val code: String, val defaultEndpoint: String, val defaultModel: String) {
    POLLINATIONS("pollinations", "https://text.pollinations.ai/openai", "openai"),
    OLLAMA("ollama", "http://127.0.0.1:11434/v1/chat/completions", "qwen2.5-coder:7b"),
    OPENROUTER("openrouter", "https://openrouter.ai/api/v1/chat/completions", "meta-llama/llama-3.3-70b-instruct:free"),
    GROQ("groq", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile"),
    CUSTOM("custom", "https://text.pollinations.ai/openai", "gpt-4o-mini"),
    LOCAL_PROBE("local_probe", "", "");

    companion object {
        fun fromCode(raw: String?): AiProvider? = entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) }
    }
}

enum class FilterMode(val index: Int) {
    ALL(0),
    HEALTHY(1),
    DEAD(2),
    BROWSER(3),
    CF(4);
}

data class StudioStrings(
    val appTitle: String,
    val badge: String,
    val themeDark: String,
    val themeLight: String,

    val cardBatchTitle: String,
    val lblSource: String,
    val cueSource: String,
    val btnPickFile: String,
    val lblProxy: String,
    val cueProxy: String,
    val btnRunBatch: String,
    val btnStop: String,
    val btnShareOut: String,
    val btnOpenOut: String,
    val chkAutoHeal: String,

    val cardSiteTitle: String,
    val lblSiteUrl: String,
    val aiProvPollinations: String,
    val aiProvOllama: String,
    val aiProvOpenrouter: String,
    val aiProvGroq: String,
    val aiProvCustom: String,
    val aiProvLocalProbe: String,
    val cueAiKey: String,
    val btnBuildJson: String,
    val btnCopyShare: String,
    val btnCopyPrompt: String,

    val statsReady: String,
    val statsReadyDesktop: String,
    val btnVerify: String,
    val btnMerge: String,
    val btnClear: String,
    val fltAll: String,
    val fltHealthy: String,
    val fltDead: String,
    val fltBrowser: String,
    val fltCf: String,

    val logReady: String,
    val stHealthy: String,
    val stBrowser: String,
    val stCf: String,
    val stBadCover: String,
    val stDead: String,
    val stCancelled: String,

    val errEmptyInput: String,
    val errBadUrl: String,
    val msgBuilding: String,
    val msgAiBuilding: String,
    val msgStopReq: String,
    val msgCopiedShare: String,
    val msgCopiedPrompt: String,
    val msgNeedBuild: String,
    val msgNoOutputYet: String,
    val logStartCheck: String,
    val logStartHeal: String,
    val logDoneTag: String,
    val logStoppedTag: String,
    val lblProbing: String,
    val lblTotal: String,
    val lblHealthy: String,
    val lblWebview: String,
    val lblCf: String,
    val lblDead: String,
    val logCheckErr: String,
    val logHealErr: String,
    val logBuildFail: String,
    val logMergePrefix: String,
    val logMergeFail: String,
    val logRowLoaded: String,
    val logOpenedOutput: String,
    val lblShareChooser: String,
) {
    fun providerLabel(p: AiProvider): String = when (p) {
        AiProvider.POLLINATIONS -> aiProvPollinations
        AiProvider.OLLAMA -> aiProvOllama
        AiProvider.OPENROUTER -> aiProvOpenrouter
        AiProvider.GROQ -> aiProvGroq
        AiProvider.CUSTOM -> aiProvCustom
        AiProvider.LOCAL_PROBE -> aiProvLocalProbe
    }

    fun filterLabel(f: FilterMode): String = when (f) {
        FilterMode.ALL -> fltAll
        FilterMode.HEALTHY -> fltHealthy
        FilterMode.DEAD -> fltDead
        FilterMode.BROWSER -> fltBrowser
        FilterMode.CF -> fltCf
    }

    fun badgeFor(platformName: String): String = "v$APP_VERSION · $platformName · UTF-8"

    fun logReadyFor(platformName: String): String =
        logReady.replace("Android Studio", "$platformName Studio")

    fun outputActionLabel(isDesktop: Boolean): String =
        if (isDesktop) btnOpenOut else btnShareOut

    fun statsReadyFor(isDesktop: Boolean): String =
        if (isDesktop) statsReadyDesktop else statsReady
}

object I18n {
    fun get(lang: Lang): StudioStrings = when (lang) {
        Lang.ZH_CN -> ZH_CN
        Lang.ZH_TW -> ZH_TW
        Lang.EN -> EN
    }

    private val ZH_CN = StudioStrings(
        appTitle = "HGhubX Studio v$APP_VERSION",
        badge = "v$APP_VERSION · Android · UTF-8",
        themeDark = "深色模式",
        themeLight = "浅色模式",
        cardBatchTitle = "批量巡检与自动修复",
        lblSource = "源包/链接:",
        cueSource = "输入源链接或选择本地 .json / .txt",
        btnPickFile = "选文件",
        lblProxy = "代理:",
        cueProxy = "127.0.0.1:7890",
        btnRunBatch = "一键巡检修复",
        btnStop = "停止",
        btnShareOut = "分享输出",
        btnOpenOut = "打开输出",
        chkAutoHeal = "修复导出",
        cardSiteTitle = "单站 & 免费 AI 制源",
        lblSiteUrl = "单站网址:",
        aiProvPollinations = "Pollinations 免费AI(免Key)",
        aiProvOllama = "本地 Ollama (免费)",
        aiProvOpenrouter = "OpenRouter Free",
        aiProvGroq = "Groq Free",
        aiProvCustom = "自定义 OpenAI API",
        aiProvLocalProbe = "本地探针 (不用AI)",
        cueAiKey = "API Key (选填)",
        btnBuildJson = "一键制作 .json",
        btnCopyShare = "复制分享码",
        btnCopyPrompt = "复制提示词",
        statsReady = "就绪：点击列表项可带入单站网址，长按/分享可导出至 HGhubX。",
        statsReadyDesktop = "就绪：点击列表项可带入单站网址，完成后可打开输出目录导入 HGhubX。",
        btnVerify = "校验",
        btnMerge = "合并",
        btnClear = "清空",
        fltAll = "全部",
        fltHealthy = "健康秒播",
        fltDead = "失效/坏封面",
        fltBrowser = "端内",
        fltCf = "WAF/CF",
        logReady = "HGhubX Android Studio v$APP_VERSION 已就绪（默认深色）。支持批量巡检修复导出 .json/.zip、免费 AI / 本地探针一键制源与 Ed25519 自动签名。\n",
        stHealthy = "健康秒播",
        stBrowser = "端内浏览器",
        stCf = "WAF/CF拦截",
        stBadCover = "封面异常",
        stDead = "已失效",
        stCancelled = "已取消",
        errEmptyInput = "请先输入源链接或点击「选文件」导入 .json / .txt。",
        errBadUrl = "请输入有效的目标网站网址（例如 https://caiji.dyttzyapi.com）。",
        msgBuilding = "正在连接目标网站执行本地自动探测、分类抓取、封面检测与 Ed25519 签名...",
        msgAiBuilding = "正在请求 AI 引擎自动分析网页并编写 HGhubX v1 脚本（超时将自动回退内置探针）...",
        msgStopReq = "[停止请求] 已中断所有进行中的网络请求，正在安全收尾...",
        msgCopiedShare = "[已复制] hghubx-src:// 分享码已复制到剪贴板，可直接导入 HGhubX！",
        msgCopiedPrompt = "[已复制] 发给 AI 的官方规范提示词（已带入目标网址）已复制到剪贴板！",
        msgNeedBuild = "[提示] 请先生成一个网站插件。",
        msgNoOutputYet = "[提示] 当前还没有可分享的输出文件，请先执行修复导出或制作单站 .json。",
        logStartCheck = "开始协程并发健康巡检（已启用多线路故障转移探测）...",
        logStartHeal = "开始同站镜像复活、并发替代源补位、v1.9 规范升级与导出...",
        logDoneTag = "巡检完成",
        logStoppedTag = "已手动停止",
        lblProbing = "巡检中",
        lblTotal = "总计",
        lblHealthy = "健康",
        lblWebview = "端内",
        lblCf = "WAF/CF",
        lblDead = "失效",
        logCheckErr = "[错误] 加载或检测输入源失败",
        logHealErr = "[错误] 自动修复与导出失败",
        logBuildFail = "[制作失败] 原因",
        logMergePrefix = "[合并完成]",
        logMergeFail = "[合并失败]",
        logRowLoaded = "[已带入单站网址]",
        logOpenedOutput = "[已打开输出位置]",
        lblShareChooser = "分享 HGhubX 输出文件",
    )

    private val ZH_TW = StudioStrings(
        appTitle = "HGhubX Studio v$APP_VERSION",
        badge = "v$APP_VERSION · Android · UTF-8",
        themeDark = "深色模式",
        themeLight = "淺色模式",
        cardBatchTitle = "批次巡檢與自動修復",
        lblSource = "源包/連結:",
        cueSource = "輸入源連結或選擇本機 .json / .txt",
        btnPickFile = "選檔案",
        lblProxy = "代理:",
        cueProxy = "127.0.0.1:7890",
        btnRunBatch = "一鍵巡檢修復",
        btnStop = "停止",
        btnShareOut = "分享輸出",
        btnOpenOut = "開啟輸出",
        chkAutoHeal = "修復匯出",
        cardSiteTitle = "單站 & 免費 AI 製源",
        lblSiteUrl = "單站網址:",
        aiProvPollinations = "Pollinations 免費AI(免Key)",
        aiProvOllama = "本機 Ollama (免費)",
        aiProvOpenrouter = "OpenRouter Free",
        aiProvGroq = "Groq Free",
        aiProvCustom = "自訂 OpenAI API",
        aiProvLocalProbe = "本機探針 (不用AI)",
        cueAiKey = "API Key (選填)",
        btnBuildJson = "一鍵製作 .json",
        btnCopyShare = "複製分享碼",
        btnCopyPrompt = "複製提示詞",
        statsReady = "就緒：點擊列表項目可帶入單站網址，完成後可直接分享匯入 HGhubX。",
        statsReadyDesktop = "就緒：點擊列表項目可帶入單站網址，完成後可開啟輸出目錄匯入 HGhubX。",
        btnVerify = "校驗",
        btnMerge = "合併",
        btnClear = "清空",
        fltAll = "全部",
        fltHealthy = "健康秒播",
        fltDead = "失效/壞封面",
        fltBrowser = "端內",
        fltCf = "WAF/CF",
        logReady = "HGhubX Android Studio v$APP_VERSION 已就緒（預設深色）。支援批次巡檢修復匯出 .json/.zip、免費 AI / 本機探針一鍵製源與 Ed25519 自動簽名。\n",
        stHealthy = "健康秒播",
        stBrowser = "端內瀏覽器",
        stCf = "WAF/CF攔截",
        stBadCover = "封面異常",
        stDead = "已失效",
        stCancelled = "已取消",
        errEmptyInput = "請先輸入源連結或點擊「選檔案」匯入 .json / .txt。",
        errBadUrl = "請輸入有效的目標網站網址（例如 https://caiji.dyttzyapi.com）。",
        msgBuilding = "正在連線目標網站執行本機自動探測、分類擷取、封面檢測與 Ed25519 簽名...",
        msgAiBuilding = "正在請求 AI 引擎自動分析網頁並編寫 HGhubX v1 腳本（逾時將自動回退內建探針）...",
        msgStopReq = "[停止請求] 已中斷所有進行中的網路請求，正在安全收尾...",
        msgCopiedShare = "[已複製] hghubx-src:// 分享碼已複製到剪貼簿，可直接匯入 HGhubX！",
        msgCopiedPrompt = "[已複製] 發給 AI 的官方規範提示詞（已帶入目標網址）已複製到剪貼簿！",
        msgNeedBuild = "[提示] 請先製作一個網站外掛。",
        msgNoOutputYet = "[提示] 目前尚無可分享的輸出檔案，請先執行修復匯出或製作單站 .json。",
        logStartCheck = "開始協程併發健康巡檢（已啟用多線路故障轉移探測）...",
        logStartHeal = "開始同站鏡像復活、併發替代源補位、v1.9 規範升級與匯出...",
        logDoneTag = "巡檢完成",
        logStoppedTag = "已手動停止",
        lblProbing = "巡檢中",
        lblTotal = "總計",
        lblHealthy = "健康",
        lblWebview = "端內",
        lblCf = "WAF/CF",
        lblDead = "失效",
        logCheckErr = "[錯誤] 載入或檢測輸入源失敗",
        logHealErr = "[錯誤] 自動修復與匯出失敗",
        logBuildFail = "[製作失敗] 原因",
        logMergePrefix = "[合併完成]",
        logMergeFail = "[合併失敗]",
        logRowLoaded = "[已帶入單站網址]",
        logOpenedOutput = "[已開啟輸出位置]",
        lblShareChooser = "分享 HGhubX 輸出檔案",
    )

    private val EN = StudioStrings(
        appTitle = "HGhubX Studio v$APP_VERSION",
        badge = "v$APP_VERSION · Android · UTF-8",
        themeDark = "Dark",
        themeLight = "Light",
        cardBatchTitle = "Batch Check & Auto-Heal",
        lblSource = "Source:",
        cueSource = "URL or pick local .json / .txt",
        btnPickFile = "File",
        lblProxy = "Proxy:",
        cueProxy = "127.0.0.1:7890",
        btnRunBatch = "Check & Heal",
        btnStop = "Stop",
        btnShareOut = "Share Out",
        btnOpenOut = "Open Out",
        chkAutoHeal = "Auto-Heal",
        cardSiteTitle = "Single-Site & Free AI Builder",
        lblSiteUrl = "Site URL:",
        aiProvPollinations = "Pollinations Free (No Key)",
        aiProvOllama = "Local Ollama (Free)",
        aiProvOpenrouter = "OpenRouter Free",
        aiProvGroq = "Groq Free",
        aiProvCustom = "Custom OpenAI API",
        aiProvLocalProbe = "Local Probe (No AI)",
        cueAiKey = "API Key (opt)",
        btnBuildJson = "Build .json",
        btnCopyShare = "Copy Share",
        btnCopyPrompt = "AI Prompt",
        statsReady = "Ready: Tap any row to load into Site URL; share generated .json/.zip to HGhubX.",
        statsReadyDesktop = "Ready: Click any row to load into Site URL; open output folder to import .json/.zip into HGhubX.",
        btnVerify = "Verify",
        btnMerge = "Merge",
        btnClear = "Clear",
        fltAll = "All",
        fltHealthy = "Healthy",
        fltDead = "Dead",
        fltBrowser = "WebView",
        fltCf = "WAF/CF",
        logReady = "HGhubX Android Studio v$APP_VERSION ready (Default Dark). Batch check/heal/zip export, Free AI & local site builder, automatic Ed25519 signing.\n",
        stHealthy = "Healthy",
        stBrowser = "WebView",
        stCf = "WAF/CF",
        stBadCover = "Bad Cover",
        stDead = "Dead",
        stCancelled = "Cancelled",
        errEmptyInput = "Please enter a bundle URL or pick a local .json / .txt file.",
        errBadUrl = "Please enter a valid website URL (e.g. https://caiji.dyttzyapi.com).",
        msgBuilding = "Probing target site locally, extracting categories, checking covers, and signing with Ed25519...",
        msgAiBuilding = "Requesting AI engine to analyze site & build HGhubX v1 script (auto-fallback if unreachable)...",
        msgStopReq = "[Stop] Cancelling in-flight requests safely...",
        msgCopiedShare = "[Copied] hghubx-src:// share code copied to clipboard!",
        msgCopiedPrompt = "[Copied] Official HGhubX AI prompt (with target URL injected) copied!",
        msgNeedBuild = "[Info] Please build a website plugin first.",
        msgNoOutputYet = "[Info] No output file yet; run Check & Heal or Build .json first.",
        logStartCheck = "Starting concurrent health check (multi-line failover enabled)...",
        logStartHeal = "Starting mirror revival, replacement discovery, v1.9 upgrade & export...",
        logDoneTag = "Done",
        logStoppedTag = "Stopped",
        lblProbing = "Probing",
        lblTotal = "Total",
        lblHealthy = "Healthy",
        lblWebview = "WebView",
        lblCf = "WAF/CF",
        lblDead = "Dead",
        logCheckErr = "[Error] Failed to load or check input",
        logHealErr = "[Error] Auto-heal failed",
        logBuildFail = "[Build Failed] Reason",
        logMergePrefix = "[Merged]",
        logMergeFail = "[Merge Failed]",
        logRowLoaded = "[Loaded into Site URL]",
        logOpenedOutput = "[Opened output]",
        lblShareChooser = "Share HGhubX Output",
    )
}
