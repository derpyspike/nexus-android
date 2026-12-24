/*
 * Copyright (c) 2026 Jentastic contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
@file:Suppress("MagicNumber", "TooManyFunctions")

package org.meshtastic.core.model

import okio.ByteString.Companion.toByteString

/**
 * The Curve25519 arithmetic MeshCore identities need, in plain Kotlin for common code: an Ed25519 public key from a
 * private key, and MeshCore's key exchange (the peer's Ed25519 key turned into a Montgomery `u`, then X25519).
 *
 * Ported from TweetNaCl (public domain): field elements are sixteen 16-bit limbs held in Longs. The ladder and the
 * conditional swaps follow TweetNaCl and do not branch on secret bits.
 */
internal object Curve25519 {
    private const val LIMBS = 16
    private const val KEY_SIZE = 32

    private fun gf(vararg init: Long): LongArray = LongArray(LIMBS).also { init.copyInto(it) }

    private val GF0 = gf()
    private val GF1 = gf(1)
    private val A24 = gf(0xDB41, 1)
    private val D2 =
        gf(
            0xf159,
            0x26b2,
            0x9b94,
            0xebd6,
            0xb156,
            0x8283,
            0x149a,
            0x00e0,
            0xd130,
            0xeef3,
            0x80f2,
            0x198e,
            0xfce7,
            0x56df,
            0xd9dc,
            0x2406,
        )
    private val BASE_X =
        gf(
            0xd51a,
            0x8f25,
            0x2d60,
            0xc956,
            0xa7b2,
            0x9525,
            0xc760,
            0x692c,
            0xdc5c,
            0xfdd6,
            0xe231,
            0xc0a4,
            0x53fe,
            0xcd6e,
            0x36d3,
            0x2169,
        )
    private val BASE_Y =
        gf(
            0x6658,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
            0x6666,
        )

    private fun carry(o: LongArray) {
        for (i in 0 until LIMBS) {
            o[i] += 1L shl 16
            val c = o[i] shr 16
            if (i < LIMBS - 1) o[i + 1] += c - 1 else o[0] += 38 * (c - 1)
            o[i] -= c shl 16
        }
    }

    /** Swaps [p] and [q] when [b] is 1, leaves them when it is 0, without branching on [b]. */
    private fun select(p: LongArray, q: LongArray, b: Int) {
        val mask = (b - 1).toLong().inv()
        for (i in 0 until LIMBS) {
            val t = mask and (p[i] xor q[i])
            p[i] = p[i] xor t
            q[i] = q[i] xor t
        }
    }

    private fun pack(out: ByteArray, n: LongArray) {
        val t = n.copyOf()
        val m = LongArray(LIMBS)
        carry(t)
        carry(t)
        carry(t)
        repeat(2) {
            m[0] = t[0] - 0xffed
            for (i in 1 until LIMBS - 1) {
                m[i] = t[i] - 0xffff - ((m[i - 1] shr 16) and 1)
                m[i - 1] = m[i - 1] and 0xffff
            }
            m[15] = t[15] - 0x7fff - ((m[14] shr 16) and 1)
            val b = ((m[15] shr 16) and 1).toInt()
            m[14] = m[14] and 0xffff
            select(t, m, 1 - b)
        }
        for (i in 0 until LIMBS) {
            out[2 * i] = (t[i] and 0xff).toByte()
            out[2 * i + 1] = (t[i] shr 8).toByte()
        }
    }

    private fun unpack(o: LongArray, n: ByteArray) {
        for (i in 0 until LIMBS) o[i] = (n[2 * i].toLong() and 0xff) + ((n[2 * i + 1].toLong() and 0xff) shl 8)
        o[15] = o[15] and 0x7fff
    }

    private fun add(o: LongArray, a: LongArray, b: LongArray) {
        for (i in 0 until LIMBS) o[i] = a[i] + b[i]
    }

    private fun sub(o: LongArray, a: LongArray, b: LongArray) {
        for (i in 0 until LIMBS) o[i] = a[i] - b[i]
    }

    private fun mul(o: LongArray, a: LongArray, b: LongArray) {
        val t = LongArray(2 * LIMBS - 1)
        for (i in 0 until LIMBS) for (j in 0 until LIMBS) t[i + j] += a[i] * b[j]
        for (i in 0 until LIMBS - 1) t[i] += 38 * t[i + LIMBS]
        for (i in 0 until LIMBS) o[i] = t[i]
        carry(o)
        carry(o)
    }

    private fun square(o: LongArray, a: LongArray) = mul(o, a, a)

    private fun invert(o: LongArray, i: LongArray) {
        val c = i.copyOf()
        for (a in 253 downTo 0) {
            square(c, c)
            if (a != 2 && a != 4) mul(c, c, i)
        }
        c.copyInto(o)
    }

    private fun parity(a: LongArray): Int {
        val d = ByteArray(KEY_SIZE)
        pack(d, a)
        return d[0].toInt() and 1
    }

    /** X25519: [scalar] (clamped here) times the Montgomery point [u]. */
    fun x25519(scalar: ByteArray, u: ByteArray): ByteArray {
        val z = scalar.copyOf(KEY_SIZE)
        z[31] = ((z[31].toInt() and 127) or 64).toByte()
        z[0] = (z[0].toInt() and 248).toByte()
        val x = LongArray(LIMBS)
        unpack(x, u)
        val a = gf(1)
        val b = x.copyOf()
        val c = gf()
        val d = gf(1)
        val e = gf()
        val f = gf()
        for (i in 254 downTo 0) {
            val r = (z[i shr 3].toInt() shr (i and 7)) and 1
            select(a, b, r)
            select(c, d, r)
            add(e, a, c)
            sub(a, a, c)
            add(c, b, d)
            sub(b, b, d)
            square(d, e)
            square(f, a)
            mul(a, c, a)
            mul(c, b, e)
            add(e, a, c)
            sub(a, a, c)
            square(b, a)
            sub(c, d, f)
            mul(a, c, A24)
            add(a, a, d)
            mul(c, c, a)
            mul(a, d, f)
            mul(d, b, x)
            square(b, e)
            select(a, b, r)
            select(c, d, r)
        }
        invert(c, c)
        mul(a, a, c)
        return ByteArray(KEY_SIZE).also { pack(it, a) }
    }

    /** The Montgomery `u = (1 + y) / (1 - y)` of an Ed25519 public key, as MeshCore and libsodium convert it. */
    fun edwardsToMontgomery(edPublic: ByteArray): ByteArray {
        val y = LongArray(LIMBS)
        unpack(y, edPublic)
        val num = gf()
        val den = gf()
        add(num, GF1, y)
        sub(den, GF1, y)
        invert(den, den)
        mul(num, num, den)
        return ByteArray(KEY_SIZE).also { pack(it, num) }
    }

    private fun pointAdd(p: Array<LongArray>, q: Array<LongArray>) {
        val a = gf()
        val b = gf()
        val c = gf()
        val d = gf()
        val t = gf()
        val e = gf()
        val f = gf()
        val g = gf()
        val h = gf()
        sub(a, p[1], p[0])
        sub(t, q[1], q[0])
        mul(a, a, t)
        add(b, p[0], p[1])
        add(t, q[0], q[1])
        mul(b, b, t)
        mul(c, p[3], q[3])
        mul(c, c, D2)
        mul(d, p[2], q[2])
        add(d, d, d)
        sub(e, b, a)
        sub(f, d, c)
        add(g, d, c)
        add(h, b, a)
        mul(p[0], e, f)
        mul(p[1], h, g)
        mul(p[2], g, f)
        mul(p[3], e, h)
    }

    private fun pointSwap(p: Array<LongArray>, q: Array<LongArray>, b: Int) {
        for (i in 0 until 4) select(p[i], q[i], b)
    }

    private fun identityPoint() = arrayOf(GF0.copyOf(), GF1.copyOf(), GF1.copyOf(), GF0.copyOf())

    /** [scalar] (32 bytes, little-endian) times the point [q]; [q] is used up. */
    private fun scalarMult(q: Array<LongArray>, scalar: ByteArray): Array<LongArray> {
        val p = identityPoint()
        for (i in 255 downTo 0) {
            val b = (scalar[i / 8].toInt() shr (i and 7)) and 1
            pointSwap(p, q, b)
            pointAdd(q, p)
            pointAdd(p, p)
            pointSwap(p, q, b)
        }
        return p
    }

    private fun scalarBase(scalar: ByteArray): Array<LongArray> {
        val q = arrayOf(BASE_X.copyOf(), BASE_Y.copyOf(), GF1.copyOf(), gf())
        mul(q[3], BASE_X, BASE_Y)
        return scalarMult(q, scalar)
    }

    private fun packPoint(p: Array<LongArray>): ByteArray {
        val zInverse = gf()
        val x = gf()
        val y = gf()
        invert(zInverse, p[2])
        mul(x, p[0], zInverse)
        mul(y, p[1], zInverse)
        val out = ByteArray(KEY_SIZE)
        pack(out, y)
        out[31] = (out[31].toInt() xor (parity(x) shl 7)).toByte()
        return out
    }

    /** Ed25519 public key of a clamped 32-byte scalar: the scalar times the base point, packed. */
    fun edwardsPublic(scalar: ByteArray): ByteArray = packPoint(scalarBase(scalar))

    private val D =
        gf(
            0x78a3,
            0x1359,
            0x4dca,
            0x75eb,
            0xd8ab,
            0x4141,
            0x0a4d,
            0x0070,
            0xe898,
            0x7779,
            0x4079,
            0x8cc7,
            0xfe73,
            0x2b6f,
            0x6cee,
            0x5203,
        )
    private val SQRT_M1 =
        gf(
            0xa0b0,
            0x4a0e,
            0x1b27,
            0xc4ee,
            0xe478,
            0xad2f,
            0x1806,
            0x2f43,
            0xd7a7,
            0x3dfb,
            0x0099,
            0x2b4d,
            0xdf0b,
            0x4fc1,
            0x2480,
            0x2b83,
        )

    /** The group order L, little-endian bytes. */
    private val L =
        longArrayOf(
            0xed,
            0xd3,
            0xf5,
            0x5c,
            0x1a,
            0x63,
            0x12,
            0x58,
            0xd6,
            0x9c,
            0xf7,
            0xa2,
            0xde,
            0xf9,
            0xde,
            0x14,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0x10,
        )

    /** `x` (64 signed limbs of 8 bits) reduced mod L into 32 bytes; TweetNaCl's modL. */
    private fun modL(x: LongArray): ByteArray {
        for (i in 63 downTo 32) {
            var carry = 0L
            var j = i - 32
            while (j < i - 12) {
                x[j] += carry - 16 * x[i] * L[j - (i - 32)]
                carry = (x[j] + 128) shr 8
                x[j] -= carry shl 8
                j++
            }
            x[j] += carry
            x[i] = 0
        }
        var carry = 0L
        for (j in 0 until 32) {
            x[j] += carry - (x[31] shr 4) * L[j]
            carry = x[j] shr 8
            x[j] = x[j] and 255
        }
        for (j in 0 until 32) x[j] -= carry * L[j]
        val r = ByteArray(32)
        for (i in 0 until 32) {
            x[i + 1] += x[i] shr 8
            r[i] = (x[i] and 255).toByte()
        }
        return r
    }

    /** A 64-byte hash read as a little-endian number, mod L. */
    private fun reduce(hash: ByteArray): ByteArray = modL(LongArray(64) { hash[it].toLong() and 0xff })

    /**
     * Ed25519 signature of [message] with MeshCore's 64-byte expanded [privateKey] (clamped scalar, then the nonce
     * half) and its [publicKey], as orlp/ed25519 `ed25519_sign` makes it.
     */
    fun sign(message: ByteArray, publicKey: ByteArray, privateKey: ByteArray): ByteArray {
        val r = reduce(sha512(privateKey.copyOfRange(32, 64) + message))
        val big = packPoint(scalarBase(r))
        val h = reduce(sha512(big + publicKey + message))
        val x = LongArray(64)
        for (i in 0 until 32) x[i] = r[i].toLong() and 0xff
        for (i in 0 until 32) {
            for (j in 0 until 32) x[i + j] += (h[i].toLong() and 0xff) * (privateKey[j].toLong() and 0xff)
        }
        return big + modL(x)
    }

    private fun pow2523(o: LongArray, i: LongArray) {
        val c = i.copyOf()
        for (a in 250 downTo 0) {
            square(c, c)
            if (a != 1) mul(c, c, i)
        }
        c.copyInto(o)
    }

    private fun differs(a: LongArray, b: LongArray): Boolean {
        val x = ByteArray(KEY_SIZE).also { pack(it, a) }
        val y = ByteArray(KEY_SIZE).also { pack(it, b) }
        return !x.contentEquals(y)
    }

    /** The negated point of a packed public key, or null when the bytes are not a point on the curve. */
    @Suppress("ReturnCount")
    private fun unpackNegated(packed: ByteArray): Array<LongArray>? {
        val r = arrayOf(gf(), gf(), GF1.copyOf(), gf())
        unpack(r[1], packed)
        val num = gf()
        val den = gf()
        val den2 = gf()
        val den4 = gf()
        val den6 = gf()
        val t = gf()
        val chk = gf()
        square(num, r[1])
        mul(den, num, D)
        sub(num, num, r[2])
        add(den, r[2], den)
        square(den2, den)
        square(den4, den2)
        mul(den6, den4, den2)
        mul(t, den6, num)
        mul(t, t, den)
        pow2523(t, t)
        mul(t, t, num)
        mul(t, t, den)
        mul(t, t, den)
        mul(r[0], t, den)
        square(chk, r[0])
        mul(chk, chk, den)
        if (differs(chk, num)) mul(r[0], r[0], SQRT_M1)
        square(chk, r[0])
        mul(chk, chk, den)
        if (differs(chk, num)) return null
        if (parity(r[0]) == (packed[31].toInt() and 0xff) shr 7) sub(r[0], GF0, r[0])
        mul(r[3], r[0], r[1])
        return r
    }

    /** True when [signature] (64 bytes) is [publicKey]'s Ed25519 signature of [message]. */
    @Suppress("ReturnCount")
    fun verify(message: ByteArray, signature: ByteArray, publicKey: ByteArray): Boolean {
        if (signature.size != 64 || publicKey.size != KEY_SIZE) return false
        if ((signature[63].toInt() and 0xe0) != 0) return false
        val q = unpackNegated(publicKey) ?: return false
        val h = reduce(sha512(signature.copyOfRange(0, 32) + publicKey + message))
        val p = scalarMult(q, h)
        pointAdd(p, scalarBase(signature.copyOfRange(32, 64)))
        return packPoint(p).contentEquals(signature.copyOfRange(0, 32))
    }

    private fun sha512(bytes: ByteArray): ByteArray = bytes.toByteString().sha512().toByteArray()

    /** True when every byte is zero, which a key exchange with a broken or hostile public key can produce. */
    fun isAllZero(bytes: ByteArray): Boolean = bytes.fold(0) { acc, b -> acc or b.toInt() } == 0
}
