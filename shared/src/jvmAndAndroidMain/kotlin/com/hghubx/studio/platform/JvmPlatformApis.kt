package com.hghubx.studio.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

actual class AtomicBoolean actual constructor(initial: Boolean) {
    private val delegate = java.util.concurrent.atomic.AtomicBoolean(initial)
    actual fun get(): Boolean = delegate.get()
    actual fun set(newValue: Boolean) = delegate.set(newValue)
    actual fun compareAndSet(expect: Boolean, update: Boolean): Boolean = delegate.compareAndSet(expect, update)
}

actual class AtomicInteger actual constructor(initial: Int) {
    private val delegate = java.util.concurrent.atomic.AtomicInteger(initial)
    actual fun get(): Int = delegate.get()
    actual fun set(newValue: Int) = delegate.set(newValue)
    actual fun incrementAndGet(): Int = delegate.incrementAndGet()
}

actual class PlatformLock actual constructor() {
    private val monitor = Any()
    actual fun <T> withLock(block: () -> T): T = synchronized(monitor, block)
}

actual class PlatformFile {
    val jvmFile: File

    constructor(file: File) {
        this.jvmFile = file
    }

    actual constructor(path: String) {
        this.jvmFile = File(path)
    }

    actual constructor(parent: PlatformFile, child: String) {
        this.jvmFile = File(parent.jvmFile, child)
    }

    actual val path: String get() = jvmFile.path
    actual val absolutePath: String get() = jvmFile.absolutePath
    actual val name: String get() = jvmFile.name
    actual val nameWithoutExtension: String get() = jvmFile.nameWithoutExtension
    actual val parentFile: PlatformFile? get() = jvmFile.parentFile?.let { PlatformFile(it) }
    actual val isFile: Boolean get() = jvmFile.isFile
    actual val isDirectory: Boolean get() = jvmFile.isDirectory

    actual fun exists(): Boolean = jvmFile.exists()
    actual fun mkdirs(): Boolean = jvmFile.mkdirs()
    actual fun readBytes(): ByteArray = jvmFile.readBytes()
    actual fun readText(): String = jvmFile.readText(StandardCharsets.UTF_8)
    actual fun writeBytes(bytes: ByteArray) = jvmFile.writeBytes(bytes)
    actual fun writeText(text: String) = jvmFile.writeText(text, StandardCharsets.UTF_8)

    actual fun listFiles(filter: ((PlatformFile) -> Boolean)?): List<PlatformFile> {
        val raw = jvmFile.listFiles() ?: return emptyList()
        val mapped = raw.map { PlatformFile(it) }
        return if (filter == null) mapped else mapped.filter(filter)
    }

    actual fun deleteRecursively(): Boolean = jvmFile.deleteRecursively()
}

actual object PlatformCrypto {
    private val rng = SecureRandom()

    actual fun randomBytes(size: Int): ByteArray {
        val out = ByteArray(size)
        rng.nextBytes(out)
        return out
    }

    actual fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    actual fun sha512(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-512").digest(data)

    actual fun ed25519PublicKeyFromSeed(seed: ByteArray): ByteArray {
        require(seed.size == 32)
        return Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().encoded
    }

    actual fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray {
        require(seed.size == 32)
        val priv = Ed25519PrivateKeyParameters(seed, 0)
        val signer = Ed25519Signer()
        signer.init(true, priv)
        signer.update(message, 0, message.size)
        return signer.generateSignature()
    }

    actual fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        return try {
            val pk = Ed25519PublicKeyParameters(publicKey, 0)
            val verifier = Ed25519Signer()
            verifier.init(false, pk)
            verifier.update(message, 0, message.size)
            verifier.verifySignature(signature)
        } catch (_: Exception) {
            false
        }
    }
}

actual object PlatformZip {
    actual fun gzipCompress(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        return bos.toByteArray()
    }

    actual fun gzipDecompress(gz: ByteArray): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(gz)).use { it.readBytes() }
    }

    actual fun writeZip(outZip: PlatformFile, entries: List<Pair<String, ByteArray>>) {
        outZip.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outZip.jvmFile)).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }
}

actual fun systemLocaleTag(): String = Locale.getDefault().toLanguageTag()

actual fun createTempDirectory(prefix: String): PlatformFile =
    PlatformFile(Files.createTempDirectory(prefix).toFile())
