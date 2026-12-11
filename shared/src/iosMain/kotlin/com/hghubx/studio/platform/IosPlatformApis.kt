@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.hghubx.studio.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.BooleanVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA512
import platform.CoreCrypto.CC_SHA512_DIGEST_LENGTH
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSLocale
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.preferredLanguages
import platform.Foundation.writeToFile
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.posix.memcpy
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.crc32
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2_
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.concurrent.AtomicInt

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

actual class AtomicBoolean actual constructor(initial: Boolean) {
    private val delegate = AtomicInt(if (initial) 1 else 0)
    actual fun get(): Boolean = delegate.value != 0
    actual fun set(newValue: Boolean) {
        delegate.value = if (newValue) 1 else 0
    }
    actual fun compareAndSet(expect: Boolean, update: Boolean): Boolean =
        delegate.compareAndSet(if (expect) 1 else 0, if (update) 1 else 0)
}

actual class AtomicInteger actual constructor(initial: Int) {
    private val delegate = AtomicInt(initial)
    actual fun get(): Int = delegate.value
    actual fun set(newValue: Int) {
        delegate.value = newValue
    }
    actual fun incrementAndGet(): Int = delegate.addAndGet(1)
}

actual class PlatformLock actual constructor() {
    private val lock = NSRecursiveLock()
    actual fun <T> withLock(block: () -> T): T {
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }
}

actual class PlatformFile {
    actual val path: String

    actual constructor(path: String) {
        this.path = normalizePath(path)
    }

    actual constructor(parent: PlatformFile, child: String) {
        val cleanParent = parent.path.trimEnd('/')
        val cleanChild = child.trimStart('/')
        this.path = normalizePath(if (cleanParent.isEmpty()) "/$cleanChild" else "$cleanParent/$cleanChild")
    }

    actual val absolutePath: String get() = path

    actual val name: String
        get() = path.trimEnd('/').substringAfterLast('/')

    actual val nameWithoutExtension: String
        get() {
            val n = name
            val dot = n.lastIndexOf('.')
            return if (dot > 0) n.substring(0, dot) else n
        }

    actual val parentFile: PlatformFile?
        get() {
            val trimmed = path.trimEnd('/')
            val idx = trimmed.lastIndexOf('/')
            return when {
                idx < 0 -> null
                idx == 0 -> if (trimmed == "/") null else PlatformFile("/")
                else -> PlatformFile(trimmed.substring(0, idx))
            }
        }

    actual val isFile: Boolean
        get() = memScoped {
            val isDir = alloc<BooleanVar>()
            val ok = NSFileManager.defaultManager.fileExistsAtPath(path, isDirectory = isDir.ptr)
            ok && !isDir.value
        }

    actual val isDirectory: Boolean
        get() = memScoped {
            val isDir = alloc<BooleanVar>()
            val ok = NSFileManager.defaultManager.fileExistsAtPath(path, isDirectory = isDir.ptr)
            ok && isDir.value
        }

    actual fun exists(): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)

    actual fun mkdirs(): Boolean {
        if (isDirectory) return true
        return NSFileManager.defaultManager.createDirectoryAtPath(
            path = path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null
        )
    }

    actual fun readBytes(): ByteArray {
        val data = NSData.dataWithContentsOfFile(path)
            ?: throw IllegalStateException("Cannot read file: $path")
        return data.toByteArray()
    }

    actual fun readText(): String = readBytes().decodeToString()

    actual fun writeBytes(bytes: ByteArray) {
        parentFile?.mkdirs()
        val data = bytes.toNSData()
        val ok = data.writeToFile(path, atomically = true)
        if (!ok) throw IllegalStateException("Cannot write file: $path")
    }

    actual fun writeText(text: String) = writeBytes(text.encodeToByteArray())

    actual fun listFiles(filter: ((PlatformFile) -> Boolean)?): List<PlatformFile> {
        val items = NSFileManager.defaultManager.contentsOfDirectoryAtPath(path, error = null) ?: return emptyList()
        val mapped = items.mapNotNull { it as? String }.map { PlatformFile(this, it) }
        return if (filter == null) mapped else mapped.filter(filter)
    }

    actual fun deleteRecursively(): Boolean {
        if (!exists()) return true
        return NSFileManager.defaultManager.removeItemAtPath(path, error = null)
    }

    companion object {
        private fun normalizePath(raw: String): String {
            if (raw.isEmpty()) return ""
            val collapsed = raw.replace("//", "/")
            return if (collapsed.length > 1) collapsed.trimEnd('/') else collapsed
        }
    }
}

internal fun NSData.toByteArray(): ByteArray {
    val len = this.length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    val src = this.bytes ?: return ByteArray(0)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), src, this.length)
    }
    return out
}

internal fun ByteArray.toNSData(): NSData {
    if (this.isEmpty()) return NSData()
    return this.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = this.size.toULong())
    }
}

actual object PlatformCrypto {
    actual fun randomBytes(size: Int): ByteArray {
        val out = ByteArray(size)
        if (size > 0) {
            out.usePinned { pinned ->
                SecRandomCopyBytes(kSecRandomDefault, size.toULong(), pinned.addressOf(0))
            }
        }
        return out
    }

    actual fun sha256(data: ByteArray): ByteArray {
        val out = ByteArray(CC_SHA256_DIGEST_LENGTH)
        out.usePinned { outPinned ->
            if (data.isEmpty()) {
                CC_SHA256(null, 0u, outPinned.addressOf(0).reinterpret())
            } else {
                data.usePinned { inPinned ->
                    CC_SHA256(inPinned.addressOf(0), data.size.toUInt(), outPinned.addressOf(0).reinterpret())
                }
            }
        }
        return out
    }

    actual fun sha512(data: ByteArray): ByteArray {
        val out = ByteArray(CC_SHA512_DIGEST_LENGTH)
        out.usePinned { outPinned ->
            if (data.isEmpty()) {
                CC_SHA512(null, 0u, outPinned.addressOf(0).reinterpret())
            } else {
                data.usePinned { inPinned ->
                    CC_SHA512(inPinned.addressOf(0), data.size.toUInt(), outPinned.addressOf(0).reinterpret())
                }
            }
        }
        return out
    }

    actual fun ed25519PublicKeyFromSeed(seed: ByteArray): ByteArray =
        PureEd25519.publicKeyFromSeed(seed, ::sha512)

    actual fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray =
        PureEd25519.sign(seed, message, ::sha512)

    actual fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean =
        PureEd25519.verify(publicKey, message, signature, ::sha512)
}

actual object PlatformZip {
    private fun zlibDeflate(raw: ByteArray, windowBits: Int): ByteArray = memScoped {
        val stream = alloc<z_stream>()
        val initRc = deflateInit2_(
            strm = stream.ptr,
            level = Z_DEFAULT_COMPRESSION,
            method = Z_DEFLATED,
            windowBits = windowBits,
            memLevel = 8,
            strategy = Z_DEFAULT_STRATEGY,
            version = ZLIB_VERSION,
            stream_size = sizeOf<z_stream>().toInt()
        )
        if (initRc != Z_OK) throw IllegalStateException("deflateInit2 failed: $initRc")

        val chunks = ArrayList<ByteArray>()
        var total = 0
        try {
            val chunkSize = 16384
            val outBuf = ByteArray(chunkSize)

            fun drain(flushMode: Int) {
                while (true) {
                    outBuf.usePinned { outPinned ->
                        stream.next_out = outPinned.addressOf(0).reinterpret()
                        stream.avail_out = chunkSize.toUInt()
                        val rc = deflate(stream.ptr, flushMode)
                        val produced = chunkSize - stream.avail_out.toInt()
                        if (produced > 0) {
                            chunks.add(outBuf.copyOf(produced))
                            total += produced
                        }
                        if (rc == Z_STREAM_END) return
                        if (rc != Z_OK) throw IllegalStateException("deflate failed: $rc")
                        if (stream.avail_out > 0u) return
                    }
                }
            }

            if (raw.isEmpty()) {
                stream.next_in = null
                stream.avail_in = 0u
                drain(Z_FINISH)
            } else {
                raw.usePinned { inPinned ->
                    stream.next_in = inPinned.addressOf(0).reinterpret()
                    stream.avail_in = raw.size.toUInt()
                    drain(Z_FINISH)
                }
            }
        } finally {
            deflateEnd(stream.ptr)
        }

        val result = ByteArray(total)
        var pos = 0
        for (c in chunks) {
            c.copyInto(result, pos)
            pos += c.size
        }
        result
    }

    actual fun gzipCompress(raw: ByteArray): ByteArray = zlibDeflate(raw, 15 + 16)

    actual fun gzipDecompress(gz: ByteArray): ByteArray = memScoped {
        if (gz.isEmpty()) return ByteArray(0)
        val stream = alloc<z_stream>()
        val initRc = inflateInit2_(
            strm = stream.ptr,
            windowBits = 15 + 32,
            version = ZLIB_VERSION,
            stream_size = sizeOf<z_stream>().toInt()
        )
        if (initRc != Z_OK) throw IllegalStateException("inflateInit2 failed: $initRc")

        val chunks = ArrayList<ByteArray>()
        var total = 0
        try {
            val chunkSize = 16384
            val outBuf = ByteArray(chunkSize)
            gz.usePinned { inPinned ->
                stream.next_in = inPinned.addressOf(0).reinterpret()
                stream.avail_in = gz.size.toUInt()
                while (true) {
                    outBuf.usePinned { outPinned ->
                        stream.next_out = outPinned.addressOf(0).reinterpret()
                        stream.avail_out = chunkSize.toUInt()
                        val rc = inflate(stream.ptr, Z_NO_FLUSH)
                        val produced = chunkSize - stream.avail_out.toInt()
                        if (produced > 0) {
                            chunks.add(outBuf.copyOf(produced))
                            total += produced
                        }
                        if (rc == Z_STREAM_END) break
                        if (rc != Z_OK) throw IllegalStateException("inflate failed: $rc")
                        if (stream.avail_in == 0u && produced == 0) break
                    }
                }
            }
        } finally {
            inflateEnd(stream.ptr)
        }

        val result = ByteArray(total)
        var pos = 0
        for (c in chunks) {
            c.copyInto(result, pos)
            pos += c.size
        }
        result
    }

    private fun computeCrc32(bytes: ByteArray): UInt {
        if (bytes.isEmpty()) return 0u
        return bytes.usePinned { pinned ->
            crc32(0uL, pinned.addressOf(0).reinterpret<UByteVar>(), bytes.size.toUInt()).toUInt()
        }
    }

    actual fun writeZip(outZip: PlatformFile, entries: List<Pair<String, ByteArray>>) {
        val body = ArrayList<Byte>()
        val centralDir = ArrayList<Byte>()

        fun MutableList<Byte>.putU16(v: Int) {
            add((v and 0xFF).toByte())
            add(((v ushr 8) and 0xFF).toByte())
        }

        fun MutableList<Byte>.putU32(v: Long) {
            add((v and 0xFF).toByte())
            add(((v ushr 8) and 0xFF).toByte())
            add(((v ushr 16) and 0xFF).toByte())
            add(((v ushr 24) and 0xFF).toByte())
        }

        fun MutableList<Byte>.putBytes(b: ByteArray) {
            for (byte in b) add(byte)
        }

        for ((rawName, rawBytes) in entries) {
            val nameBytes = rawName.encodeToByteArray()
            val crc = computeCrc32(rawBytes).toLong() and 0xFFFFFFFFL
            val compressed = if (rawBytes.isNotEmpty()) zlibDeflate(rawBytes, -15) else rawBytes
            val useDeflate = rawBytes.isNotEmpty() && compressed.size < rawBytes.size
            val method = if (useDeflate) 8 else 0
            val payload = if (useDeflate) compressed else rawBytes
            val localOffset = body.size.toLong()

            // Local file header
            body.putU32(0x04034b50L)
            body.putU16(20) // version needed
            body.putU16(0x0800) // UTF-8 flag
            body.putU16(method)
            body.putU16(0) // mod time
            body.putU16(0) // mod date
            body.putU32(crc)
            body.putU32(payload.size.toLong())
            body.putU32(rawBytes.size.toLong())
            body.putU16(nameBytes.size)
            body.putU16(0) // extra len
            body.putBytes(nameBytes)
            body.putBytes(payload)

            // Central directory header
            centralDir.putU32(0x02014b50L)
            centralDir.putU16(20) // version made by
            centralDir.putU16(20) // version needed
            centralDir.putU16(0x0800) // UTF-8 flag
            centralDir.putU16(method)
            centralDir.putU16(0)
            centralDir.putU16(0)
            centralDir.putU32(crc)
            centralDir.putU32(payload.size.toLong())
            centralDir.putU32(rawBytes.size.toLong())
            centralDir.putU16(nameBytes.size)
            centralDir.putU16(0) // extra len
            centralDir.putU16(0) // comment len
            centralDir.putU16(0) // disk number
            centralDir.putU16(0) // internal attrs
            centralDir.putU32(0) // external attrs
            centralDir.putU32(localOffset)
            centralDir.putBytes(nameBytes)
        }

        val cdOffset = body.size.toLong()
        val cdSize = centralDir.size.toLong()
        body.addAll(centralDir)

        // End of central directory record
        body.putU32(0x06054b50L)
        body.putU16(0)
        body.putU16(0)
        body.putU16(entries.size)
        body.putU16(entries.size)
        body.putU32(cdSize)
        body.putU32(cdOffset)
        body.putU16(0)

        outZip.writeBytes(body.toByteArray())
    }
}

actual fun systemLocaleTag(): String {
    val first = NSLocale.preferredLanguages.firstOrNull() as? String
    return first ?: "en-US"
}

actual fun createTempDirectory(prefix: String): PlatformFile {
    val base = NSTemporaryDirectory().trimEnd('/')
    val dir = PlatformFile("$base/$prefix-${NSUUID().UUIDString}")
    dir.mkdirs()
    return dir
}
