package com.hghubx.studio.platform

/**
 * Pure Kotlin RFC 8032 Ed25519 implementation (based on TweetNaCl's 16-limb GF(2^255-19) arithmetic).
 * Used natively on Apple/iOS targets (backed by CoreCrypto CC_SHA512) and cross-tested against
 * RFC 8032 vectors and BouncyCastle on JVM/Android.
 */
object PureEd25519 {
    private val GF0 = LongArray(16)
    private val GF1 = LongArray(16).also { it[0] = 1L }

    private val D = longArrayOf(
        0x78a3, 0x1359, 0x4dca, 0x75eb, 0xd8ab, 0x4141, 0x0a4d, 0x0070,
        0xe898, 0x7779, 0x4079, 0x8cc7, 0xfe73, 0x2b6f, 0x6cee, 0x5203
    )
    private val D2 = longArrayOf(
        0xf159, 0x26b2, 0x9b94, 0xebd6, 0xb156, 0x8283, 0x149a, 0x00e0,
        0xd130, 0xeef3, 0x80f2, 0x198e, 0xfce7, 0x56df, 0xd9dc, 0x2406
    )
    private val X = longArrayOf(
        0xd51a, 0x8f25, 0x2d60, 0xc956, 0xa7b2, 0x9525, 0xc760, 0x692c,
        0xdc5c, 0xfdd6, 0xe231, 0xc0a4, 0x53fe, 0xcd6e, 0x36d3, 0x2169
    )
    private val Y = longArrayOf(
        0x6658, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666,
        0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666, 0x6666
    )
    private val I = longArrayOf(
        0xa0b0, 0x4a0e, 0x1b27, 0xc4ee, 0xe478, 0xad2f, 0x1806, 0x2f43,
        0xd7a7, 0x3dfb, 0x0099, 0x2b4d, 0xdf0b, 0x4fc1, 0x2480, 0x2b83
    )
    private val L = longArrayOf(
        0xed, 0xd3, 0xf5, 0x5c, 0x1a, 0x63, 0x12, 0x58,
        0xd6, 0x9c, 0xf7, 0xa2, 0xde, 0xf9, 0xde, 0x14,
        0, 0, 0, 0, 0, 0, 0, 0,
        0, 0, 0, 0, 0, 0, 0, 0x10
    )

    private fun gf(): LongArray = LongArray(16)

    private fun set25519(r: LongArray, a: LongArray) {
        for (i in 0 until 16) r[i] = a[i]
    }

    private fun car25519(o: LongArray) {
        for (i in 0 until 16) {
            o[i] += 1L shl 16
            val c = o[i] shr 16
            if (i < 15) {
                o[i + 1] += c - 1L
            } else {
                o[0] += 38L * (c - 1L)
            }
            o[i] -= c shl 16
        }
    }

    private fun sel25519(p: LongArray, q: LongArray, b: Int) {
        val c = -(b.toLong())
        for (i in 0 until 16) {
            val t = c and (p[i] xor q[i])
            p[i] = p[i] xor t
            q[i] = q[i] xor t
        }
    }

    private fun pack25519(o: ByteArray, n: LongArray) {
        val m = gf()
        val t = gf()
        for (i in 0 until 16) t[i] = n[i]
        car25519(t)
        car25519(t)
        car25519(t)
        for (j in 0 until 2) {
            m[0] = t[0] - 0xffedL
            for (i in 1 until 15) {
                m[i] = t[i] - 0xffffL - ((m[i - 1] shr 16) and 1L)
                m[i - 1] = m[i - 1] and 0xffffL
            }
            m[15] = t[15] - 0x7fffL - ((m[14] shr 16) and 1L)
            val b = ((m[15] shr 16) and 1L).toInt()
            m[14] = m[14] and 0xffffL
            sel25519(t, m, 1 - b)
        }
        for (i in 0 until 16) {
            o[2 * i] = (t[i] and 0xffL).toByte()
            o[2 * i + 1] = ((t[i] shr 8) and 0xffL).toByte()
        }
    }

    private fun neq25519(a: LongArray, b: LongArray): Int {
        val c = ByteArray(32)
        val d = ByteArray(32)
        pack25519(c, a)
        pack25519(d, b)
        var diff = 0
        for (i in 0 until 32) diff = diff or ((c[i].toInt() xor d[i].toInt()) and 0xff)
        return if (diff == 0) 0 else 1
    }

    private fun par25519(a: LongArray): Int {
        val d = ByteArray(32)
        pack25519(d, a)
        return d[0].toInt() and 1
    }

    private fun unpack25519(o: LongArray, n: ByteArray) {
        for (i in 0 until 16) {
            o[i] = (n[2 * i].toInt() and 0xff).toLong() + ((n[2 * i + 1].toInt() and 0xff).toLong() shl 8)
        }
        o[15] = o[15] and 0x7fffL
    }

    private fun A(o: LongArray, a: LongArray, b: LongArray) {
        for (i in 0 until 16) o[i] = a[i] + b[i]
    }

    private fun Z(o: LongArray, a: LongArray, b: LongArray) {
        for (i in 0 until 16) o[i] = a[i] - b[i]
    }

    private fun M(o: LongArray, a: LongArray, b: LongArray) {
        val t = LongArray(31)
        for (i in 0 until 16) {
            for (j in 0 until 16) {
                t[i + j] += a[i] * b[j]
            }
        }
        for (i in 0 until 15) t[i] += 38L * t[i + 16]
        for (i in 0 until 16) o[i] = t[i]
        car25519(o)
        car25519(o)
    }

    private fun S(o: LongArray, a: LongArray) {
        M(o, a, a)
    }

    private fun inv25519(o: LongArray, i: LongArray) {
        val c = gf()
        set25519(c, i)
        for (a in 253 downTo 0) {
            S(c, c)
            if (a != 2 && a != 4) M(c, c, i)
        }
        set25519(o, c)
    }

    private fun pow2523(o: LongArray, i: LongArray) {
        val c = gf()
        set25519(c, i)
        for (a in 250 downTo 0) {
            S(c, c)
            if (a != 1) M(c, c, i)
        }
        set25519(o, c)
    }

    private fun add(p: Array<LongArray>, q: Array<LongArray>) {
        val a = gf()
        val b = gf()
        val c = gf()
        val d = gf()
        val t = gf()
        val e = gf()
        val f = gf()
        val g = gf()
        val h = gf()

        Z(a, p[1], p[0])
        Z(t, q[1], q[0])
        M(a, a, t)
        A(b, p[0], p[1])
        A(t, q[0], q[1])
        M(b, b, t)
        M(c, p[3], q[3])
        M(c, c, D2)
        M(d, p[2], q[2])
        A(d, d, d)
        Z(e, b, a)
        Z(f, d, c)
        A(g, d, c)
        A(h, b, a)

        M(p[0], e, f)
        M(p[1], h, g)
        M(p[2], g, f)
        M(p[3], e, h)
    }

    private fun cswap(p: Array<LongArray>, q: Array<LongArray>, b: Int) {
        for (i in 0 until 4) sel25519(p[i], q[i], b)
    }

    private fun pack(r: ByteArray, p: Array<LongArray>) {
        val tx = gf()
        val ty = gf()
        val zi = gf()
        inv25519(zi, p[2])
        M(tx, p[0], zi)
        M(ty, p[1], zi)
        pack25519(r, ty)
        r[31] = (r[31].toInt() xor (par25519(tx) shl 7)).toByte()
    }

    private fun scalarmult(p: Array<LongArray>, q: Array<LongArray>, s: ByteArray) {
        set25519(p[0], GF0)
        set25519(p[1], GF1)
        set25519(p[2], GF1)
        set25519(p[3], GF0)
        val qCopy = Array(4) { idx -> q[idx].copyOf() }
        for (i in 255 downTo 0) {
            val b = ((s[i / 8].toInt() ushr (i and 7)) and 1)
            cswap(p, qCopy, b)
            add(qCopy, p)
            add(p, p)
            cswap(p, qCopy, b)
        }
    }

    private fun scalarbase(p: Array<LongArray>, s: ByteArray) {
        val q = Array(4) { gf() }
        set25519(q[0], X)
        set25519(q[1], Y)
        set25519(q[2], GF1)
        M(q[3], X, Y)
        scalarmult(p, q, s)
    }

    private fun unpackneg(r: Array<LongArray>, p: ByteArray): Int {
        val t = gf()
        val chk = gf()
        val num = gf()
        val den = gf()
        val den2 = gf()
        val den4 = gf()
        val den6 = gf()

        set25519(r[2], GF1)
        unpack25519(r[1], p)
        S(num, r[1])
        M(den, num, D)
        Z(num, num, r[2])
        A(den, r[2], den)

        S(den2, den)
        S(den4, den2)
        M(den6, den4, den2)
        M(t, den6, num)
        M(t, t, den)

        pow2523(t, t)
        M(t, t, num)
        M(t, t, den)
        M(t, t, den)
        M(r[0], t, den)

        S(chk, r[0])
        M(chk, chk, den)
        if (neq25519(chk, num) != 0) M(r[0], r[0], I)

        S(chk, r[0])
        M(chk, chk, den)
        if (neq25519(chk, num) != 0) return -1

        if (par25519(r[0]) == ((p[31].toInt() ushr 7) and 1)) Z(r[0], GF0, r[0])

        M(r[3], r[0], r[1])
        return 0
    }

    private fun modL(r: ByteArray, rOffset: Int, x: LongArray) {
        for (i in 63 downTo 32) {
            var carry = 0L
            for (j in i - 32 until i - 12) {
                x[j] += carry - 16L * x[i] * L[j - (i - 32)]
                carry = (x[j] + 128L) shr 8
                x[j] -= carry shl 8
            }
            x[i - 12] += carry
            x[i] = 0L
        }
        var carry = 0L
        val n = x[31] shr 4
        for (j in 0 until 32) {
            x[j] += carry - n * L[j]
            carry = x[j] shr 8
            x[j] = x[j] and 255L
        }
        for (j in 0 until 32) x[j] -= carry * L[j]
        for (i in 0 until 32) {
            x[i + 1] += x[i] shr 8
            r[rOffset + i] = (x[i] and 255L).toByte()
        }
    }

    private fun reduce(r: ByteArray) {
        val x = LongArray(64)
        for (i in 0 until 64) x[i] = (r[i].toInt() and 0xff).toLong()
        r.fill(0)
        modL(r, 0, x)
    }

    fun publicKeyFromSeed(seed: ByteArray, sha512: (ByteArray) -> ByteArray = PlatformCrypto::sha512): ByteArray {
        require(seed.size == 32) { "Ed25519 seed must be 32 bytes" }
        val d = sha512(seed).copyOf()
        d[0] = (d[0].toInt() and 248).toByte()
        d[31] = ((d[31].toInt() and 127) or 64).toByte()
        val p = Array(4) { gf() }
        scalarbase(p, d)
        val pk = ByteArray(32)
        pack(pk, p)
        return pk
    }

    fun sign(seed: ByteArray, message: ByteArray, sha512: (ByteArray) -> ByteArray = PlatformCrypto::sha512): ByteArray {
        require(seed.size == 32) { "Ed25519 seed must be 32 bytes" }
        val d = sha512(seed).copyOf()
        d[0] = (d[0].toInt() and 248).toByte()
        d[31] = ((d[31].toInt() and 127) or 64).toByte()

        val pk = ByteArray(32)
        val p = Array(4) { gf() }
        scalarbase(p, d)
        pack(pk, p)

        // r = SHA512(d[32..63] || message) mod L
        val rInput = ByteArray(32 + message.size)
        d.copyInto(rInput, 0, 32, 64)
        message.copyInto(rInput, 32)
        val r = sha512(rInput).copyOf()
        reduce(r)

        val R = Array(4) { gf() }
        scalarbase(R, r)
        val sig = ByteArray(64)
        pack(sig, R) // sig[0..31] = R

        // h = SHA512(R || pk || message) mod L
        val hInput = ByteArray(64 + message.size)
        sig.copyInto(hInput, 0, 0, 32)
        pk.copyInto(hInput, 32, 0, 32)
        message.copyInto(hInput, 64)
        val h = sha512(hInput).copyOf()
        reduce(h)

        val x = LongArray(64)
        for (i in 0 until 32) x[i] = (r[i].toInt() and 0xff).toLong()
        for (i in 0 until 32) {
            val hi = (h[i].toInt() and 0xff).toLong()
            for (j in 0 until 32) {
                x[i + j] += hi * (d[j].toInt() and 0xff).toLong()
            }
        }
        modL(sig, 32, x)
        return sig
    }

    fun verify(
        publicKey: ByteArray,
        message: ByteArray,
        signature: ByteArray,
        sha512: (ByteArray) -> ByteArray = PlatformCrypto::sha512,
    ): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false

        // Reject non-canonical S >= L (RFC 8032 strictness check)
        if (!isScalarLessThanL(signature, 32)) return false

        val p = Array(4) { gf() }
        if (unpackneg(p, publicKey) != 0) return false

        val hInput = ByteArray(64 + message.size)
        signature.copyInto(hInput, 0, 0, 32)
        publicKey.copyInto(hInput, 32, 0, 32)
        message.copyInto(hInput, 64)
        val h = sha512(hInput).copyOf()
        reduce(h)

        val q = Array(4) { gf() }
        val rPt = Array(4) { gf() }
        scalarmult(q, p, h)
        val sBytes = signature.copyOfRange(32, 64)
        scalarbase(rPt, sBytes)
        add(q, rPt)

        val check = ByteArray(32)
        pack(check, q)
        var diff = 0
        for (i in 0 until 32) {
            diff = diff or ((check[i].toInt() xor signature[i].toInt()) and 0xff)
        }
        return diff == 0
    }

    private fun isScalarLessThanL(buf: ByteArray, offset: Int): Boolean {
        for (i in 31 downTo 0) {
            val sb = buf[offset + i].toInt() and 0xff
            val lb = L[i].toInt() and 0xff
            if (sb < lb) return true
            if (sb > lb) return false
        }
        return false
    }
}
