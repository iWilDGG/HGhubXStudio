package com.hghubx.studio.core

import com.hghubx.studio.model.APP_VERSION
import com.hghubx.studio.model.Lang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ReplacementCandidate(
    val name: String,
    val url: String,
    val backups: String = "",
)

data class HealOptions(
    val outDir: File,
    val maxReplacements: Int = 6,
    val timeoutMs: Int = 10000,
    val createZips: Boolean = true,
    val cancelFlag: AtomicBoolean? = null,
)

data class HealReport(
    val healthyKept: Int,
    val webviewKept: Int,
    val revivedCount: Int,
    val replacedCount: Int,
    val droppedDeadCount: Int,
    val upgradedMacCmsCount: Int,
    val standaloneExported: Int,
    val flagshipFile: File,
    val enhancedFile: File,
    val standaloneDir: File,
    val reportFile: File,
    val zipStandaloneFile: File?,
    val zipFlagshipFile: File?,
    val zipEnhancedFile: File?,
)

object Healer {
    val BUILTIN_REPLACEMENTS = listOf(
        ReplacementCandidate("非凡资源", "https://cj.ffzyapi.com/api.php/provide/vod/", "https://ffzy5.tv,https://api.ffzyapi.com"),
        ReplacementCandidate("电影天堂资源", "https://caiji.dyttzyapi.com/api.php/provide/vod/"),
        ReplacementCandidate("快车资源", "https://caiji.kuaichezy.org/api.php/provide/vod/"),
        ReplacementCandidate("优质资源", "https://api.yzzy-api.com/inc/apijson_vod.php"),
        ReplacementCandidate("番号资源", "https://fhapi9.com/api.php/provide/vod/"),
        ReplacementCandidate("暴风资源", "https://bfzyapi.com/api.php/provide/vod/"),
        ReplacementCandidate("量子资源", "https://cj.lziapi.com/api.php/provide/vod/"),
        ReplacementCandidate("无尽资源", "https://api.wujinapi.me/api.php/provide/vod/"),
        ReplacementCandidate("森林资源", "https://slapibf.com/api.php/provide/vod/"),
        ReplacementCandidate("杏吧资源", "https://xingba111.com/api.php/provide/vod/"),
        ReplacementCandidate("华为吧资源", "https://huawei8.live/api.php/provide/vod/"),
        ReplacementCandidate("极速资源", "https://jszyapi.com/api.php/provide/vod/"),
        ReplacementCandidate("卧龙资源", "https://collect.wolongzy.cc/api.php/provide/vod/"),
        ReplacementCandidate("乐播资源", "https://lbapi9.com/api.php/provide/vod/"),
        ReplacementCandidate("索尼资源", "https://suoniapi.com/api.php/provide/vod/"),
        ReplacementCandidate("玉兔资源", "https://apiyutu.com/api.php/provide/vod/"),
    )

    private val INTENTIONAL_SIBLINGS = setOf(
        "com.settingapp.pornhub",
        "com.settingapp.pornhub-vr",
        "com.settingapp.18av-anime",
        "com.hghubx.pektino",
        "com.pektino.reel",
        "maccms.bfzyapi.com",
        "com.zaka.bfdongman",
    )

    fun isIntentionalSibling(id: String): Boolean = INTENTIONAL_SIBLINGS.contains(id.lowercase())

    private fun sanitizeFilePart(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            sb.append(if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '.' || c == '-' || c == '_') c else '-')
        }
        return sb.toString()
    }

    private fun optimizeUnsignedPackage(
        src: SourceMeta,
        bestOrigin: String,
        timeoutMs: Int,
        ks: KeyStore,
        cancelFlag: AtomicBoolean?,
        onUpgraded: () -> Unit,
    ): String {
        if (src.hasSignature && src.sigPublicKey != ks.pubB64) {
            return src.rawPkgJson
        }
        if (src.isMacCms && src.apiUrl != null) {
            val missingUa = !src.rawPkgJson.contains("User-Agent")
            val emptyChannels = src.rawPkgJson.contains("\"channels\":[]")
            val missingShortcuts = !src.rawPkgJson.contains("\"shortcuts\"")
            if (missingUa || emptyChannels || missingShortcuts) {
                val backups = src.allOrigins.filter { !it.equals(bestOrigin, ignoreCase = true) }.joinToString(",")
                val targetUrl = if (bestOrigin.isNotEmpty() && !bestOrigin.equals(src.primaryOrigin, ignoreCase = true)) {
                    bestOrigin
                } else {
                    src.apiUrl
                }
                val built = runCatching {
                    SiteBuilder.buildWebsitePlugin(
                        BuildOptions(
                            url = targetUrl,
                            backupUrlsCsv = backups,
                            customName = src.name,
                            timeoutMs = minOf(timeoutMs, 8000),
                            cancelFlag = cancelFlag,
                        ),
                        ks
                    )
                }.getOrNull()
                if (built != null && built.kind == SiteKind.MACCMS_JSON && built.itemCount > 0) {
                    onUpgraded()
                    return built.packageJson
                }
            }
        }
        return runCatching { HghubxCrypto.reSignPackageObject(JSONObject(src.rawPkgJson), ks) }.getOrDefault(src.rawPkgJson)
    }

    private fun tryReviveDeadHost(
        deadHost: String,
        deadName: String,
        timeoutMs: Int,
        ks: KeyStore,
        cancelFlag: AtomicBoolean?,
    ): BuildResult? {
        val baseDom = HghubxCrypto.extractBaseDomain(deadHost)
        if (baseDom.length < 4 || !HghubxCrypto.isValidWildcardDomain(baseDom)) return null
        for (pfx in listOf("api.", "cj.", "caiji.", "www.", "beiyong.")) {
            if (cancelFlag?.get() == true) return null
            val candHost = "$pfx$baseDom"
            if (candHost.equals(deadHost, ignoreCase = true)) continue
            val mac = SiteBuilder.probeMacCmsEndpoint("https://$candHost", null, minOf(timeoutMs, 6000), cancelFlag) ?: continue
            val ok = mac.itemCount > 0 && (mac.coverHttp == 0 || mac.coverHttp in 200..399)
            if (!ok) continue
            val built = runCatching {
                SiteBuilder.buildWebsitePlugin(
                    BuildOptions(url = mac.apiUrl, customName = deadName, timeoutMs = minOf(timeoutMs, 7000), cancelFlag = cancelFlag),
                    ks
                )
            }.getOrNull()
            if (built != null) return built
        }
        return null
    }

    private fun writeBundleFiles(jsonFile: File, txtFile: File, pkgs: List<String>): Pair<ByteArray, ByteArray> {
        val jsonStr = "{\"bundleVersion\":1,\"sources\":[${pkgs.joinToString(",")}]}\n"
        val jsonBytes = jsonStr.toByteArray(StandardCharsets.UTF_8)
        jsonFile.writeBytes(jsonBytes)
        val share = "${HghubxCrypto.encodePrefixedShare("hghubx-bundle://", jsonStr)}\n"
        val shareBytes = share.toByteArray(StandardCharsets.UTF_8)
        txtFile.writeBytes(shareBytes)
        return jsonBytes to shareBytes
    }

    private fun writeZip(outZip: File, entries: List<Pair<String, ByteArray>>) {
        ZipOutputStream(FileOutputStream(outZip)).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    suspend fun autoHealAndExport(
        summary: CheckSummary,
        opts: HealOptions,
        ks: KeyStore,
        onLog: (String) -> Unit,
    ): HealReport = coroutineScope {
        opts.outDir.mkdirs()
        val standaloneDir = File(opts.outDir, "standalone").apply { mkdirs() }
        val seenHosts = HashSet<String>()
        val flagshipPkgs = ArrayList<String>()
        val enhancedPkgs = ArrayList<String>()
        val standaloneMem = ArrayList<Pair<String, ByteArray>>()
        val reportSb = StringBuilder()
        reportSb.append('\uFEFF')
        reportSb.append("HGhubX Android Studio v$APP_VERSION - 自动巡检、v1.9 优化与替代源修复报告\r\n")
        reportSb.append("==================================================================\r\n")

        var healthyKept = 0
        var webviewKept = 0
        var revivedCount = 0
        var replacedCount = 0
        var droppedDeadCount = 0
        var upgradedCount = 0

        fun saveStandalone(host: String, id: String, pkgJson: String) {
            val fname = "${sanitizeFilePart(host)}__${sanitizeFilePart(id)}.json"
            val bytes = "$pkgJson\n".toByteArray(StandardCharsets.UTF_8)
            File(standaloneDir, fname).writeBytes(bytes)
            standaloneMem.add(fname to bytes)
        }

        // 1. Healthy sources sorted by lowest latency
        val healthySorted = summary.results.withIndex()
            .filter { it.value.status == HealthStatus.HEALTHY }
            .sortedBy { it.value.latencyMs }

        for ((idx, r) in healthySorted) {
            if (opts.cancelFlag?.get() == true) break
            val src = summary.sources[idx]
            val effectiveHost = if (r.bestOrigin.isNotEmpty()) HghubxCrypto.extractHost(r.bestOrigin) else src.host
            val dedupKey = if (isIntentionalSibling(src.id)) "sibling:${src.id}" else effectiveHost
            if (!seenHosts.add(dedupKey)) continue
            if (!isIntentionalSibling(src.id)) {
                seenHosts.add(src.host)
                seenHosts.add(effectiveHost)
            }
            val pkgBytes = optimizeUnsignedPackage(src, r.bestOrigin, opts.timeoutMs, ks, opts.cancelFlag) {
                upgradedCount++
            }
            flagshipPkgs.add(pkgBytes)
            enhancedPkgs.add(pkgBytes)
            saveStandalone(effectiveHost, src.id, pkgBytes)
            healthyKept++
            reportSb.append("[保留健康] ${src.id} | ${src.name} | $effectiveHost | ${r.latencyMs}ms\r\n")
        }

        // 2. Keep WebView & third-party signed CF sources in Enhanced
        summary.results.forEachIndexed { idx, r ->
            if (opts.cancelFlag?.get() == true) return@forEachIndexed
            val src = summary.sources[idx]
            if (r.status == HealthStatus.BROWSER_REQUIRED || (r.status == HealthStatus.BLOCKED_OR_CF && src.hasSignature)) {
                val dedupKey = if (isIntentionalSibling(src.id)) "sibling:${src.id}" else src.host
                if (!seenHosts.add(dedupKey)) return@forEachIndexed
                val pkgBytes = if (src.hasSignature && src.sigPublicKey != ks.pubB64) {
                    src.rawPkgJson
                } else {
                    runCatching { HghubxCrypto.reSignPackageObject(JSONObject(src.rawPkgJson), ks) }.getOrDefault(src.rawPkgJson)
                }
                enhancedPkgs.add(pkgBytes)
                saveStandalone(src.host, src.id, pkgBytes)
                webviewKept++
                reportSb.append("[增强保留] ${src.id} | ${src.name} | ${r.status.label(Lang.ZH_CN)}\r\n")
            }
        }

        // 3. Mirror revival for dead sources
        onLog("正在对 ${summary.deadCount} 个失效源执行同站镜像复活探测...")
        summary.results.forEachIndexed { idx, r ->
            if (opts.cancelFlag?.get() == true) return@forEachIndexed
            if (r.status != HealthStatus.DEAD && r.status != HealthStatus.BAD_COVER) return@forEachIndexed
            val src = summary.sources[idx]
            droppedDeadCount++
            reportSb.append("[检出失效] ${src.id} | ${src.name} | ${r.detail}\r\n")
            if (revivedCount < 8) {
                val built = tryReviveDeadHost(src.host, src.name, opts.timeoutMs, ks, opts.cancelFlag)
                if (built != null) {
                    val newHost = HghubxCrypto.extractHost(built.origin)
                    if (seenHosts.add(newHost)) {
                        flagshipPkgs.add(built.packageJson)
                        enhancedPkgs.add(built.packageJson)
                        saveStandalone(newHost, built.id, built.packageJson)
                        revivedCount++
                        onLog("[镜像复活] ${src.host} -> ${built.origin} (${built.latencyMs}ms, ${built.itemCount}条视频)")
                        reportSb.append("[镜像复活] ${src.host} -> ${built.origin} (${built.latencyMs}ms)\r\n")
                    }
                }
            }
        }

        // 4. Concurrent built-in replacement pool
        val wantRep = minOf(opts.maxReplacements, BUILTIN_REPLACEMENTS.size)
        if (opts.cancelFlag?.get() != true && wantRep > 0 && (summary.deadCount > 0 || summary.healthyCount == 0)) {
            val candidates = BUILTIN_REPLACEMENTS.mapNotNull { cand ->
                val chost = HghubxCrypto.extractHost(cand.url)
                if (seenHosts.contains(chost)) null else cand to chost
            }.distinctBy { it.second }

            if (candidates.isNotEmpty()) {
                onLog("正在并发探测 ${candidates.size} 个内置高速替代源（目标补位 $wantRep 个）...")
                val sem = Semaphore(6)
                val foundCnt = AtomicInteger(0)
                val builtList = candidates.map { (cand, chost) ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            if (opts.cancelFlag?.get() == true || foundCnt.get() >= wantRep) return@withPermit null
                            val built = runCatching {
                                SiteBuilder.buildWebsitePlugin(
                                    BuildOptions(url = cand.url, backupUrlsCsv = cand.backups, customName = cand.name, timeoutMs = minOf(opts.timeoutMs, 7500), cancelFlag = opts.cancelFlag),
                                    ks
                                )
                            }.getOrNull()
                            if (built != null && built.kind == SiteKind.MACCMS_JSON && built.itemCount > 0 && (built.coverHttp == 0 || built.coverHttp in 200..399)) {
                                foundCnt.incrementAndGet()
                                Triple(cand, chost, built)
                            } else null
                        }
                    }
                }.awaitAll().filterNotNull()

                for ((cand, chost, built) in builtList) {
                    if (replacedCount >= wantRep) break
                    if (!seenHosts.add(chost)) continue
                    flagshipPkgs.add(built.packageJson)
                    enhancedPkgs.add(built.packageJson)
                    saveStandalone(chost, built.id, built.packageJson)
                    replacedCount++
                    onLog("[替代补位] ${cand.name} ($chost) | ${built.latencyMs}ms | ${built.itemCount}条视频 | ${built.channelCount}个分类")
                    reportSb.append("[替代补位] ${cand.name} ($chost) | ${built.latencyMs}ms | ${built.channelCount}分类\r\n")
                }
            }
        }

        val flagshipFile = File(opts.outDir, "hghubx-healed-flagship.json")
        val flagTxt = File(opts.outDir, "hghubx-healed-flagship.bundle.txt")
        val enhancedFile = File(opts.outDir, "hghubx-healed-enhanced.json")
        val enhTxt = File(opts.outDir, "hghubx-healed-enhanced.bundle.txt")
        val reportFile = File(opts.outDir, "health-report.txt")

        val (flagBytes, flagShareBytes) = writeBundleFiles(flagshipFile, flagTxt, flagshipPkgs)
        val (enhBytes, enhShareBytes) = writeBundleFiles(enhancedFile, enhTxt, enhancedPkgs)

        reportSb.append("\r\n总结：保留健康 $healthyKept（升级补齐 $upgradedCount 源）| 端内增强 $webviewKept | 镜像复活 $revivedCount | 替代补位 $replacedCount | 淘汰失效 $droppedDeadCount | 独立插件 ${standaloneMem.size} 个\r\n")
        val reportBytes = reportSb.toString().toByteArray(StandardCharsets.UTF_8)
        reportFile.writeBytes(reportBytes)

        var zipStandalone: File? = null
        var zipFlagship: File? = null
        var zipEnhanced: File? = null
        if (opts.createZips) {
            zipStandalone = File(opts.outDir, "hghubx-standalone-plugins.zip").also { writeZip(it, standaloneMem) }
            zipFlagship = File(opts.outDir, "hghubx-flagship-healthy.zip").also {
                writeZip(it, listOf("hghubx-healed-flagship.json" to flagBytes, "hghubx-healed-flagship.bundle.txt" to flagShareBytes, "health-report.txt" to reportBytes))
            }
            zipEnhanced = File(opts.outDir, "hghubx-enhanced-all-websites.zip").also {
                writeZip(it, listOf("hghubx-healed-enhanced.json" to enhBytes, "hghubx-healed-enhanced.bundle.txt" to enhShareBytes, "health-report.txt" to reportBytes))
            }
            onLog("[ZIP打包] 已自动生成 3 份 .zip：standalone-plugins.zip (${standaloneMem.size}插件)、flagship-healthy.zip、enhanced-all-websites.zip")
        }

        HealReport(
            healthyKept, webviewKept, revivedCount, replacedCount, droppedDeadCount, upgradedCount, standaloneMem.size,
            flagshipFile, enhancedFile, standaloneDir, reportFile, zipStandalone, zipFlagship, zipEnhanced
        )
    }

    fun mergeFolderToBundle(folder: File, outBundleFile: File): Int {
        val jsonFiles = folder.listFiles { f -> f.isFile && f.name.endsWith(".json", ignoreCase = true) }
            ?.sortedBy { it.name } ?: return 0
        val seenIds = HashSet<String>()
        val pkgs = ArrayList<String>()
        for (f in jsonFiles) {
            val obj = runCatching { JSONObject(HghubxCrypto.trimUtf8BomAndSpace(f.readText(StandardCharsets.UTF_8))) }.getOrNull() ?: continue
            val m = obj.optJSONObject("manifest") ?: continue
            val id = m.optString("id", "")
            if (id.isEmpty()) continue
            if (seenIds.add(id)) pkgs.add(obj.toString())
        }
        if (pkgs.isEmpty()) return 0
        val stem = outBundleFile.nameWithoutExtension
        val txtFile = File(outBundleFile.parentFile ?: folder, "$stem.bundle.txt")
        writeBundleFiles(outBundleFile, txtFile, pkgs)
        return pkgs.size
    }
}
