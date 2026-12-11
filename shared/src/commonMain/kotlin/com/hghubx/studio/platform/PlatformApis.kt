package com.hghubx.studio.platform

import com.hghubx.studio.core.HttpResponse
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

expect val ioDispatcher: CoroutineDispatcher

expect class AtomicBoolean(initial: Boolean = false) {
    fun get(): Boolean
    fun set(newValue: Boolean)
    fun compareAndSet(expect: Boolean, update: Boolean): Boolean
}

expect class AtomicInteger(initial: Int = 0) {
    fun get(): Int
    fun set(newValue: Int)
    fun incrementAndGet(): Int
}

expect class PlatformLock() {
    fun <T> withLock(block: () -> T): T
}

expect class PlatformFile {
    constructor(path: String)
    constructor(parent: PlatformFile, child: String)

    val path: String
    val absolutePath: String
    val name: String
    val nameWithoutExtension: String
    val parentFile: PlatformFile?
    val isFile: Boolean
    val isDirectory: Boolean

    fun exists(): Boolean
    fun mkdirs(): Boolean
    fun readBytes(): ByteArray
    fun readText(): String
    fun writeBytes(bytes: ByteArray)
    fun writeText(text: String)
    fun listFiles(filter: ((PlatformFile) -> Boolean)? = null): List<PlatformFile>
    fun deleteRecursively(): Boolean
}

expect object PlatformCrypto {
    fun randomBytes(size: Int): ByteArray
    fun sha256(data: ByteArray): ByteArray
    fun sha512(data: ByteArray): ByteArray
    fun ed25519PublicKeyFromSeed(seed: ByteArray): ByteArray
    fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray
    fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean
}

expect object PlatformZip {
    fun gzipCompress(raw: ByteArray): ByteArray
    fun gzipDecompress(gz: ByteArray): ByteArray
    fun writeZip(outZip: PlatformFile, entries: List<Pair<String, ByteArray>>)
}

expect object PlatformHttpClient {
    fun setCustomProxy(raw: String)
    fun cancelAll()
    fun fetch(
        url: String,
        accept: String,
        referer: String?,
        timeoutMs: Int,
        maxBodyBytes: Int,
        ignoreTlsErrors: Boolean,
    ): HttpResponse

    fun headOrRangeStatus(url: String, referer: String?, timeoutMs: Int): Int

    fun postJson(
        url: String,
        jsonBody: String,
        bearerToken: String?,
        timeoutMs: Int,
    ): HttpResponse
}

expect fun systemLocaleTag(): String

expect fun createTempDirectory(prefix: String): PlatformFile

@OptIn(ExperimentalEncodingApi::class)
object Base64Url {
    private val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
    private val decoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

    fun encodeNoPad(bytes: ByteArray): String = encoder.encode(bytes)

    fun decode(raw: String): ByteArray {
        val cleaned = raw.trim().filter { !it.isWhitespace() }
        return decoder.decode(cleaned)
    }
}

private val HEX_DIGITS = charArrayOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f')

fun ByteArray.toHexLower(): String {
    val out = CharArray(size * 2)
    for (i in indices) {
        val v = this[i].toInt() and 0xFF
        out[i * 2] = HEX_DIGITS[v ushr 4]
        out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
    }
    return out.concatToString()
}

fun Int.toHex4Lower(): String {
    val v = this and 0xFFFF
    return charArrayOf(
        HEX_DIGITS[(v ushr 12) and 0x0F],
        HEX_DIGITS[(v ushr 8) and 0x0F],
        HEX_DIGITS[(v ushr 4) and 0x0F],
        HEX_DIGITS[v and 0x0F],
    ).concatToString()
}
