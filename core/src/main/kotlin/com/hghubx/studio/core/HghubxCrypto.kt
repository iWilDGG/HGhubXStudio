package com.hghubx.studio.core

import com.hghubx.studio.model.Lang
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class Channel(val id: String, val label: String)
data class Shortcut(val id: String, val label: String, val icon: String)

class KeyStore private constructor(
    private val privParams: Ed25519PrivateKeyParameters,
    val pubB64: String,
    val keyId: String = "hghubx-android-studio",
) {
    fun signB64Url(payload: ByteArray): String {
        val signer = Ed25519Signer()
        signer.init(true, privParams)
        signer.update(payload, 0, payload.size)
        val sig = signer.generateSignature()
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sig)
    }

    companion object {
        fun fromSeed(seed: ByteArray): KeyStore {
            require(seed.size == 32)
            val priv = Ed25519PrivateKeyParameters(seed, 0)
            val pub = priv.generatePublicKey()
            val pubB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(pub.encoded)
            return KeyStore(priv, pubB64)
        }

        fun loadOrCreate(keyFile: File): KeyStore {
            try {
                if (keyFile.exists()) {
                    val trimmed = keyFile.readText(StandardCharsets.UTF_8).trim()
                    if (trimmed.length == 64) {
                        val seed = ByteArray(32) { i ->
                            trimmed.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                        }
                        return fromSeed(seed)
                    }
                }
            } catch (_: Exception) {
            }
            return regenerate(keyFile)
        }

        fun regenerate(keyFile: File): KeyStore {
            val seed = ByteArray(32)
            SecureRandom().nextBytes(seed)
            val hex = seed.joinToString("") { "%02x".format(it) }
            try {
                keyFile.parentFile?.mkdirs()
                keyFile.writeText("$hex\n", StandardCharsets.UTF_8)
            } catch (_: Exception) {
            }
            return fromSeed(seed)
        }
    }
}

data class PackageSpec(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val author: String = "HGhubX Studio",
    val description: String = "",
    val networkMode: String = "http",
    val origins: List<String>,
    val mediaOrigins: List<String> = emptyList(),
    val imageHosts: List<String> = emptyList(),
    val imageReferer: String? = null,
    val imageUa: String? = null,
    val coverAspect: String = "landscape",
    val channels: List<Channel> = emptyList(),
    val shortcuts: List<Shortcut> = emptyList(),
    val capSearch: Boolean = true,
    val capDetail: Boolean = true,
    val capLines: Boolean = false,
    val playbackHls: Boolean = true,
    val playbackMp4: Boolean = true,
    val code: String,
)

data class VerifyResult(
    val validSchema: Boolean,
    val hasSignature: Boolean,
    val signatureOk: Boolean,
    val id: String,
    val name: String,
    val version: String,
    val publicKey: String,
    val message: String,
)

data class AnyVerifyReport(
    val isBundle: Boolean,
    val total: Int,
    val schemaOk: Int,
    val signedCount: Int,
    val sigValid: Int,
    val sigInvalid: Int,
    val summaryText: String,
)

object HghubxCrypto {
    fun trimUtf8BomAndSpace(raw: String): String {
        val s = if (raw.startsWith("\uFEFF")) raw.substring(1) else raw
        return s.trim { it == ' ' || it == '\t' || it == '\r' || it == '\n' }
    }

    fun sha256HexLower(text: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(text.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyEd25519(payload: ByteArray, pubB64: String, sigB64: String): Boolean {
        return try {
            val dec = Base64.getUrlDecoder()
            val pubBytes = dec.decode(pubB64.trim())
            val sigBytes = dec.decode(sigB64.trim())
            if (pubBytes.size != 32 || sigBytes.size != 64) return false
            val pk = Ed25519PublicKeyParameters(pubBytes, 0)
            val verifier = Ed25519Signer()
            verifier.init(false, pk)
            verifier.update(payload, 0, payload.size)
            verifier.verifySignature(sigBytes)
        } catch (_: Exception) {
            false
        }
    }

    fun gzipCompress(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        return bos.toByteArray()
    }

    fun gzipDecompress(gz: ByteArray): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(gz)).use { it.readBytes() }
    }

    fun encodePrefixedShare(prefix: String, jsonText: String): String {
        val gz = gzipCompress(jsonText.toByteArray(StandardCharsets.UTF_8))
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(gz)
        return "$prefix$b64"
    }

    fun decodeShareOrJson(rawInput: String): String {
        val s = trimUtf8BomAndSpace(rawInput)
        for (pfx in listOf("hghubx-bundle://", "hghubx-src://")) {
            if (s.startsWith(pfx)) {
                val b64 = s.substring(pfx.length).trim()
                val gz = Base64.getUrlDecoder().decode(b64)
                return String(gzipDecompress(gz), StandardCharsets.UTF_8)
            }
        }
        return s
    }

    fun loadInputTextOrUrl(inputSpec: String, timeoutMs: Int = 15000): String {
        val trimmed = inputSpec.trim(' ', '\t', '\r', '\n', '"')
        if (trimmed.isEmpty()) throw IllegalArgumentException("Empty input")
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            val resp = HttpClient.fetch(trimmed, timeoutMs = maxOf(timeoutMs, 15000), maxBodyBytes = 24 * 1024 * 1024)
            if (resp.status !in 200..299) throw IllegalStateException("HTTP ${resp.status}")
            return decodeShareOrJson(resp.body)
        }
        if (trimmed.startsWith("hghubx-bundle://") || trimmed.startsWith("hghubx-src://") || trimmed.startsWith("{")) {
            return decodeShareOrJson(trimmed)
        }
        val f = File(trimmed)
        return decodeShareOrJson(f.readText(StandardCharsets.UTF_8))
    }

    fun buildCanonicalPayload(pkgObj: JSONObject): ByteArray {
        val m = pkgObj.optJSONObject("manifest") ?: throw IllegalArgumentException("Missing manifest")
        val id = m.optString("id", "").ifEmpty { throw IllegalArgumentException("Missing id") }
        val version = m.optString("version", "").ifEmpty { throw IllegalArgumentException("Missing version") }
        val apiVer = m.optString("apiVersion", "1").ifEmpty { "1" }
        val runtimeObj = m.optJSONObject("runtime") ?: throw IllegalArgumentException("Missing runtime")
        val runtimeKind = runtimeObj.optString("kind", "quickjs").ifEmpty { "quickjs" }
        if (!pkgObj.has("code") || pkgObj.isNull("code")) throw IllegalArgumentException("Missing code")
        val code = pkgObj.getString("code")

        val net = m.optJSONObject("network")
        val media = m.optJSONObject("media")

        val sb = StringBuilder()
        sb.append("hghubx-source-v1\n")
        sb.append("id=").append(id).append('\n')
        sb.append("version=").append(version).append('\n')
        sb.append("api=").append(apiVer).append('\n')
        sb.append("runtime=").append(runtimeKind).append('\n')

        fun joinJsonStrings(arr: JSONArray?): String {
            if (arr == null) return ""
            val items = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val v = arr.opt(i)
                if (v is String) items.add(v)
            }
            return items.joinToString(",")
        }

        sb.append("origins=").append(joinJsonStrings(net?.optJSONArray("origins"))).append('\n')
        sb.append("media=").append(joinJsonStrings(net?.optJSONArray("mediaOrigins"))).append('\n')
        sb.append("publish=").append(joinJsonStrings(net?.optJSONArray("publishOrigins"))).append('\n')
        sb.append("updates=").append(joinJsonStrings(pkgObj.optJSONArray("updateUrls"))).append('\n')

        sb.append("imgdec=")
        val imgDec = media?.optJSONObject("imageDecrypt")
        if (imgDec != null) {
            sb.append(imgDec.optString("algorithm", ""))
                .append(':')
                .append(imgDec.optString("key", ""))
                .append(':')
                .append(imgDec.optString("iv", ""))
        }
        sb.append('\n')

        sb.append("code_sha256=").append(sha256HexLower(code)).append('\n')

        val hlsU = media?.optJSONObject("hlsUnwrap")
        if (hlsU != null) {
            val chunkStr = if (hlsU.has("chunk") && !hlsU.isNull("chunk")) hlsU.opt("chunk")?.toString() ?: "" else ""
            sb.append("hlsunwrap=")
                .append(hlsU.optString("kind", ""))
                .append(':')
                .append(chunkStr)
                .append(':')
                .append(hlsU.optString("encoding", ""))
                .append('\n')
        }

        val netMode = net?.optString("mode", "")?.trim() ?: ""
        if (netMode.equals("browser", ignoreCase = true)) {
            sb.append("netmode=browser\n")
        }

        if (imgDec != null) {
            val opts = ArrayList<String>()
            if (imgDec.has("keyEncoding") && !imgDec.isNull("keyEncoding")) opts.add("enc=${imgDec.optString("keyEncoding")}")
            if (imgDec.has("offset") && !imgDec.isNull("offset")) opts.add("offset=${imgDec.optInt("offset")}")
            if (imgDec.has("limit") && !imgDec.isNull("limit")) opts.add("limit=${imgDec.optInt("limit")}")
            if (imgDec.has("stripBytes") && !imgDec.isNull("stripBytes")) opts.add("strip=${imgDec.optInt("stripBytes")}")
            if (imgDec.has("maxScanBytes") && !imgDec.isNull("maxScanBytes")) opts.add("scan=${imgDec.optInt("maxScanBytes")}")
            if (opts.isNotEmpty()) sb.append("imgdec_opts=").append(opts.joinToString(",")).append('\n')
        }

        if (hlsU != null) {
            val opts = ArrayList<String>()
            if (hlsU.has("stripBytes") && !hlsU.isNull("stripBytes")) opts.add("strip=${hlsU.optInt("stripBytes")}")
            if (hlsU.has("maxScanBytes") && !hlsU.isNull("maxScanBytes")) opts.add("scan=${hlsU.optInt("maxScanBytes")}")
            if (hlsU.has("allowFmp4") && !hlsU.isNull("allowFmp4")) {
                opts.add("fmp4=${if (hlsU.optBoolean("allowFmp4")) 1 else 0}")
            }
            if (opts.isNotEmpty()) sb.append("hlsunwrap_opts=").append(opts.joinToString(",")).append('\n')
        }

        val imgHosts = media?.optJSONArray("imageHosts")
        if (imgHosts != null && imgHosts.length() > 0) {
            sb.append("imghosts=").append(joinJsonStrings(imgHosts)).append('\n')
        }

        val hdrs = media?.optJSONObject("imageHeaders")
        if (hdrs != null && hdrs.length() > 0) {
            val entries = ArrayList<Triple<String, String, String>>()
            val keys = hdrs.keys()
            while (keys.hasNext()) {
                val origK = keys.next()
                val lk = origK.trim().lowercase()
                val v = if (hdrs.opt(origK) is String) hdrs.optString(origK).trim() else ""
                entries.add(Triple(lk, origK, v))
            }
            entries.sortWith(compareBy<Triple<String, String, String>> { it.first }.thenBy { it.second })
            for (e in entries) {
                sb.append("imgheader.").append(e.first).append('=').append(e.third).append('\n')
            }
        }

        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    fun verifyPackageJson(rawJson: String): VerifyResult {
        val clean = trimUtf8BomAndSpace(rawJson)
        val root = try {
            JSONObject(clean)
        } catch (_: Exception) {
            return VerifyResult(false, false, false, "", "", "", "", "JSON 格式无效")
        }
        val m = root.optJSONObject("manifest")
            ?: return VerifyResult(false, false, false, "", "", "", "", "缺少 manifest 字段")

        val id = m.optString("id", "")
        val name = m.optString("name", "")
        val ver = m.optString("version", "")
        val schemaVer = root.optInt("schemaVersion", 0)
        val code = root.optString("code", "")
        val schemaOk = schemaVer == 1 && id.isNotEmpty() && ver.isNotEmpty() && code.isNotEmpty()

        val payload = try {
            buildCanonicalPayload(root)
        } catch (_: Exception) {
            return VerifyResult(false, false, false, id, name, ver, "", "无法构建规范签名载荷")
        }

        val sigObj = root.optJSONObject("signature")
        if (sigObj != null) {
            val alg = sigObj.optString("algorithm", "")
            val pk = sigObj.optString("publicKey", "")
            val sig = sigObj.optString("sig", "")
            val ok = alg.equals("ed25519", ignoreCase = true) && verifyEd25519(payload, pk, sig)
            return VerifyResult(
                schemaOk, true, ok, id, name, ver, pk,
                if (ok && schemaOk) "HGhubX v1 规范与 Ed25519 签名验证通过" else "Ed25519 签名校验失败或内容被篡改"
            )
        }

        return VerifyResult(
            schemaOk, false, false, id, name, ver, "",
            if (schemaOk) "HGhubX v1 规范有效（未签名）" else "缺少必需字段"
        )
    }

    fun verifyAnyJsonLang(rawJson: String, lang: Lang): AnyVerifyReport {
        val clean = trimUtf8BomAndSpace(rawJson)
        val root = try {
            JSONObject(clean)
        } catch (_: Exception) {
            val msg = when (lang) {
                Lang.ZH_CN -> "校验失败：JSON 根节点不是有效对象。"
                Lang.ZH_TW -> "校驗失敗：JSON 根節點不是有效物件。"
                Lang.EN -> "Verification failed: JSON root is not a valid object."
            }
            return AnyVerifyReport(false, 0, 0, 0, 0, 0, msg)
        }

        val arr = root.optJSONArray("sources")
        if (arr != null) {
            var schemaOk = 0
            var signedCount = 0
            var sigValid = 0
            var sigInvalid = 0
            val failedIds = ArrayList<String>()

            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val vr = verifyPackageJson(item.toString())
                if (vr.validSchema) schemaOk++
                if (vr.hasSignature) {
                    signedCount++
                    if (vr.signatureOk) sigValid++ else {
                        sigInvalid++
                        if (failedIds.size < 10) failedIds.add(vr.id)
                    }
                }
            }
            val total = arr.length()
            val allOk = schemaOk == total && sigInvalid == 0
            val failedText = failedIds.joinToString(", ")
            val summary = when (lang) {
                Lang.ZH_CN -> "类型: SourceShareBundle 整包\n总源数: $total | 规范有效: $schemaOk/$total | 已签名: $signedCount | 验签通过: $sigValid | 验签失败: $sigInvalid\n" +
                    (if (allOk) "整包全部通过 HGhubX v1 规范与 Ed25519 签名校验！" else "整包存在规范缺失或签名失效项！") +
                    if (failedIds.isNotEmpty()) "\n验签失败 ID: $failedText" else ""
                Lang.ZH_TW -> "類型: SourceShareBundle 整包\n總源數: $total | 規範有效: $schemaOk/$total | 已簽名: $signedCount | 驗簽通過: $sigValid | 驗簽失敗: $sigInvalid\n" +
                    (if (allOk) "整包全部通過 HGhubX v1 規範與 Ed25519 簽名校驗！" else "整包存在規範缺失或簽名失效項！") +
                    if (failedIds.isNotEmpty()) "\n驗簽失敗 ID: $failedText" else ""
                Lang.EN -> "Type: SourceShareBundle\nTotal: $total | Schema Valid: $schemaOk/$total | Signed: $signedCount | Sig OK: $sigValid | Sig Failed: $sigInvalid\n" +
                    (if (allOk) "All sources passed HGhubX v1 schema and Ed25519 verification!" else "Some sources failed schema or Ed25519 verification!") +
                    if (failedIds.isNotEmpty()) "\nFailed IDs: $failedText" else ""
            }
            return AnyVerifyReport(true, total, schemaOk, signedCount, sigValid, sigInvalid, summary)
        }

        val vr = verifyPackageJson(clean)
        val verdict = if (!vr.validSchema) when (lang) {
            Lang.ZH_CN -> "HGhubX v1 规范字段缺失或异常"
            Lang.ZH_TW -> "HGhubX v1 規範欄位缺失或異常"
            Lang.EN -> "Missing or invalid HGhubX v1 manifest fields"
        } else if (!vr.hasSignature) when (lang) {
            Lang.ZH_CN -> "HGhubX v1 规范有效（未签名）"
            Lang.ZH_TW -> "HGhubX v1 規範有效（未簽名）"
            Lang.EN -> "HGhubX v1 schema valid (unsigned)"
        } else if (vr.signatureOk) when (lang) {
            Lang.ZH_CN -> "HGhubX v1 规范与 Ed25519 签名验证通过"
            Lang.ZH_TW -> "HGhubX v1 規範與 Ed25519 簽名驗證通過"
            Lang.EN -> "HGhubX v1 schema and Ed25519 signature verified"
        } else when (lang) {
            Lang.ZH_CN -> "Ed25519 签名校验失败或内容被篡改"
            Lang.ZH_TW -> "Ed25519 簽名校驗失敗或內容被竄改"
            Lang.EN -> "Ed25519 signature verification failed or payload modified"
        }

        val txt = when (lang) {
            Lang.ZH_CN -> "类型: 单源插件 (SourcePackage)\nID: ${vr.id} | 名称: ${vr.name} | 版本: ${vr.version}\n规范: ${if (vr.validSchema) "通过" else "异常"} | 签名: ${if (!vr.hasSignature) "未签名" else if (vr.signatureOk) "Ed25519 有效" else "验签失败"} | 公钥: ${vr.publicKey}\n结论: $verdict"
            Lang.ZH_TW -> "類型: 單源外掛 (SourcePackage)\nID: ${vr.id} | 名稱: ${vr.name} | 版本: ${vr.version}\n規範: ${if (vr.validSchema) "通過" else "異常"} | 簽名: ${if (!vr.hasSignature) "未簽名" else if (vr.signatureOk) "Ed25519 有效" else "驗簽失敗"} | 公鑰: ${vr.publicKey}\n結論: $verdict"
            Lang.EN -> "Type: Single Plugin (SourcePackage)\nID: ${vr.id} | Name: ${vr.name} | Version: ${vr.version}\nSchema: ${if (vr.validSchema) "Valid" else "Invalid"} | Signature: ${if (!vr.hasSignature) "Unsigned" else if (vr.signatureOk) "Ed25519 Valid" else "Verification Failed"} | Public Key: ${vr.publicKey}\nResult: $verdict"
        }
        return AnyVerifyReport(
            false, 1,
            if (vr.validSchema) 1 else 0,
            if (vr.hasSignature) 1 else 0,
            if (vr.signatureOk) 1 else 0,
            if (vr.hasSignature && !vr.signatureOk) 1 else 0,
            txt
        )
    }

    fun jsonEscape(s: String): String {
        val sb = StringBuilder(s.length + 16)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun extractHost(url: String): String {
        var rest = url.trim()
        val sch = rest.indexOf("://")
        if (sch >= 0) rest = rest.substring(sch + 3)
        val cut = rest.indexOfAny(charArrayOf('/', '?', '#'))
        if (cut >= 0) rest = rest.substring(0, cut)
        val port = rest.indexOf(':')
        if (port >= 0) rest = rest.substring(0, port)
        val lower = rest.lowercase()
        return if (lower.startsWith("www.") && lower.length > 4) lower.substring(4) else lower
    }

    fun normalizeHttpsOrigin(rawUrl: String): String {
        var rest = rawUrl.trim()
        val sch = rest.indexOf("://")
        if (sch >= 0) rest = rest.substring(sch + 3)
        val cut = rest.indexOfAny(charArrayOf('/', '?', '#'))
        if (cut >= 0) rest = rest.substring(0, cut)
        return "https://${rest.lowercase()}"
    }

    fun extractBaseDomain(host: String): String {
        val lastDot = host.lastIndexOf('.')
        if (lastDot > 0) {
            val prevDot = host.lastIndexOf('.', lastDot - 1)
            if (prevDot >= 0) return host.substring(prevDot + 1)
        }
        return host
    }

    fun isValidWildcardDomain(raw: String): Boolean {
        if (raw.length < 4 || raw.length > 253) return false
        if (raw.startsWith('.') || raw.endsWith('.')) return false
        val reserved = listOf("localhost", "local", "internal", "home.arpa")
        for (r in reserved) {
            if (raw.equals(r, ignoreCase = true) || raw.lowercase().endsWith(".$r")) return false
        }
        val labels = raw.split('.')
        if (labels.size < 2) return false
        for (lbl in labels) {
            if (lbl.isEmpty() || lbl.length > 63) return false
            if (lbl.startsWith('-') || lbl.endsWith('-')) return false
            if (lbl.any { c -> !((c in 'a'..'z') || (c in '0'..'9') || c == '-') }) return false
        }
        return !labels.last().all { it in '0'..'9' }
    }

    fun truncateUtf8Runes(raw: String, maxRunes: Int): String {
        val sb = StringBuilder()
        var count = 0
        var i = 0
        while (i < raw.length && count < maxRunes) {
            val cp = raw.codePointAt(i)
            val charCount = Character.charCount(cp)
            if (cp >= 0x20 && cp != '<'.code && cp != '>'.code) {
                sb.appendCodePoint(cp)
                count++
            }
            i += charCount
        }
        return sb.toString()
    }

    fun buildSignedPackageJson(spec: PackageSpec, ks: KeyStore): String {
        val canon = StringBuilder()
        canon.append("hghubx-source-v1\n")
        canon.append("id=").append(spec.id).append('\n')
        canon.append("version=").append(spec.version).append('\n')
        canon.append("api=1\nruntime=quickjs\n")
        canon.append("origins=").append(spec.origins.joinToString(",")).append('\n')
        canon.append("media=").append(spec.mediaOrigins.joinToString(",")).append('\n')
        canon.append("publish=\nupdates=\nimgdec=\n")
        canon.append("code_sha256=").append(sha256HexLower(spec.code)).append('\n')
        if (spec.networkMode.equals("browser", ignoreCase = true)) {
            canon.append("netmode=browser\n")
        }
        if (spec.imageHosts.isNotEmpty()) {
            canon.append("imghosts=").append(spec.imageHosts.joinToString(",")).append('\n')
        }
        if (!spec.imageReferer.isNullOrBlank()) {
            canon.append("imgheader.referer=").append(spec.imageReferer.trim()).append('\n')
        }
        if (!spec.imageUa.isNullOrBlank()) {
            canon.append("imgheader.user-agent=").append(spec.imageUa.trim()).append('\n')
        }

        val sigB64 = ks.signB64Url(canon.toString().toByteArray(StandardCharsets.UTF_8))

        val out = StringBuilder(4096)
        out.append("{\"schemaVersion\":1,\"manifest\":{\"schemaVersion\":1,\"id\":")
        out.append(jsonEscape(spec.id))
        out.append(",\"name\":").append(jsonEscape(spec.name))
        out.append(",\"version\":").append(jsonEscape(spec.version))
        out.append(",\"apiVersion\":\"1\",\"author\":").append(jsonEscape(spec.author))
        if (spec.description.isNotEmpty()) {
            out.append(",\"description\":").append(jsonEscape(spec.description))
        }
        out.append(",\"runtime\":{\"kind\":\"quickjs\",\"entry\":\"inline\"},\"network\":{")
        if (spec.networkMode.equals("browser", ignoreCase = true)) {
            out.append("\"mode\":\"browser\",")
        }
        out.append("\"origins\":[").append(spec.origins.joinToString(",") { jsonEscape(it) }).append("]")
        out.append(",\"mediaOrigins\":[").append(spec.mediaOrigins.joinToString(",") { jsonEscape(it) }).append("]")
        out.append(",\"publishOrigins\":[]},\"capabilities\":{\"home\":true,\"search\":")
        out.append(if (spec.capSearch) "true" else "false")
        out.append(",\"catalog\":{\"categories\":true,\"topics\":false,\"tags\":false,\"rankings\":false,\"authors\":false},\"detail\":{\"episodes\":")
        out.append(if (spec.capDetail) "true" else "false")
        out.append(",\"related\":false,\"comments\":false},\"playback\":{\"hls\":")
        out.append(if (spec.playbackHls) "true" else "false")
        out.append(",\"mp4\":")
        out.append(if (spec.playbackMp4) "true" else "false")
        out.append(",\"subtitles\":false},\"posts\":false,\"account\":false,\"lines\":")
        out.append(if (spec.capLines) "true" else "false")
        out.append("},\"media\":{\"coverAspect\":").append(jsonEscape(spec.coverAspect))
        if (spec.imageHosts.isNotEmpty()) {
            out.append(",\"imageHosts\":[").append(spec.imageHosts.joinToString(",") { jsonEscape(it) }).append("]")
        }
        if (!spec.imageReferer.isNullOrEmpty() || !spec.imageUa.isNullOrEmpty()) {
            out.append(",\"imageHeaders\":{")
            var needComma = false
            if (!spec.imageReferer.isNullOrEmpty()) {
                out.append("\"Referer\":").append(jsonEscape(spec.imageReferer))
                needComma = true
            }
            if (!spec.imageUa.isNullOrEmpty()) {
                if (needComma) out.append(',')
                out.append("\"User-Agent\":").append(jsonEscape(spec.imageUa))
            }
            out.append("}")
        }
        out.append("},\"catalog\":{\"channels\":[")
        out.append(spec.channels.joinToString(",") { c ->
            "{\"id\":${jsonEscape(c.id)},\"label\":${jsonEscape(c.label)},\"kind\":\"video\"}"
        })
        out.append("]")
        if (spec.shortcuts.isNotEmpty()) {
            out.append(",\"shortcuts\":[")
            out.append(spec.shortcuts.joinToString(",") { sc ->
                "{\"id\":${jsonEscape(sc.id)},\"label\":${jsonEscape(sc.label)},\"icon\":${jsonEscape(sc.icon)}}"
            })
            out.append("]")
        }
        out.append("}},\"code\":").append(jsonEscape(spec.code))
        out.append(",\"updateUrls\":[],\"signature\":{\"algorithm\":\"ed25519\",\"keyId\":")
        out.append(jsonEscape(ks.keyId))
        out.append(",\"publicKey\":").append(jsonEscape(ks.pubB64))
        out.append(",\"sig\":").append(jsonEscape(sigB64))
        out.append("}}")
        return out.toString()
    }

    fun reSignPackageObject(obj: JSONObject, ks: KeyStore): String {
        val payload = buildCanonicalPayload(obj)
        val sigB64 = ks.signB64Url(payload)
        val copy = JSONObject(obj.toString())
        copy.put(
            "signature",
            JSONObject()
                .put("algorithm", "ed25519")
                .put("keyId", ks.keyId)
                .put("publicKey", ks.pubB64)
                .put("sig", sigB64)
        )
        return copy.toString()
    }
}
