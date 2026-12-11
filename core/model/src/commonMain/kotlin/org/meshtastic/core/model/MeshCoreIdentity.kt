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
@file:Suppress("MagicNumber")

package org.meshtastic.core.model

import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.meshtastic.core.model.util.platformRandomBytes

/**
 * A MeshCore identity the app owns, separate from the identity of the connected radio: an Ed25519 key pair in
 * MeshCore's layout. [privateKey] is the 64-byte expanded form MeshCore stores (clamped scalar, then the nonce half of
 * SHA-512 of the seed), not seed plus public key.
 */
class MeshCoreIdentity private constructor(val publicKey: ByteString, val privateKey: ByteString) {
    /** The 1-byte hash MeshCore puts in a packet's source and destination fields. */
    val hash: Int
        get() = publicKey[0].toInt() and 0xFF

    /**
     * The secret this identity shares with the owner of [peerPublicKey], as MeshCore computes it: the peer's Ed25519
     * key turned into its Montgomery form, then X25519 with our scalar, with no hashing afterwards. Null for a key that
     * is not 32 bytes or that gives an all-zero secret.
     */
    fun sharedSecret(peerPublicKey: ByteString): ByteString? {
        if (peerPublicKey.size != KEY_SIZE) return null
        val u = Curve25519.edwardsToMontgomery(peerPublicKey.toByteArray())
        val secret = Curve25519.x25519(privateKey.substring(0, KEY_SIZE).toByteArray(), u)
        return if (Curve25519.isAllZero(secret)) null else secret.toByteString()
    }

    /** Ed25519 signature of [message], as MeshCore signs adverts. */
    fun sign(message: ByteArray): ByteString =
        Curve25519.sign(message, publicKey.toByteArray(), privateKey.toByteArray()).toByteString()

    override fun equals(other: Any?): Boolean = other is MeshCoreIdentity && other.publicKey == publicKey

    override fun hashCode(): Int = publicKey.hashCode()

    override fun toString(): String = "MeshCoreIdentity(${publicKey.hex()})"

    companion object {
        const val KEY_SIZE = 32
        const val PRIVATE_KEY_SIZE = 64

        /** The identity MeshCore derives from a 32-byte [seed]. */
        fun fromSeed(seed: ByteArray): MeshCoreIdentity {
            require(seed.size == KEY_SIZE) { "seed must be 32 bytes" }
            val expanded = seed.toByteString().sha512().toByteArray()
            expanded[0] = (expanded[0].toInt() and 248).toByte()
            expanded[31] = ((expanded[31].toInt() and 63) or 64).toByte()
            val public = Curve25519.edwardsPublic(expanded.copyOf(KEY_SIZE))
            return MeshCoreIdentity(public.toByteString(), expanded.toByteString())
        }

        /** A new identity from the platform's secure random source. */
        fun generate(): MeshCoreIdentity = fromSeed(platformRandomBytes(KEY_SIZE))

        /**
         * A stored identity, or null when the keys are the wrong size or the public key does not belong to the private
         * key, so a damaged store is never used to sign in anywhere.
         */
        fun restore(publicKey: ByteString, privateKey: ByteString): MeshCoreIdentity? {
            if (publicKey.size != KEY_SIZE || privateKey.size != PRIVATE_KEY_SIZE) return null
            val derived = Curve25519.edwardsPublic(privateKey.substring(0, KEY_SIZE).toByteArray()).toByteString()
            return if (derived == publicKey) MeshCoreIdentity(publicKey, privateKey) else null
        }
    }
}

/** True when [signature] is the Ed25519 signature of [message] by the owner of [publicKey]. */
fun verifyMeshCoreSignature(publicKey: ByteString, message: ByteArray, signature: ByteString): Boolean =
    Curve25519.verify(message, signature.toByteArray(), publicKey.toByteArray())

/** MeshCore's packet cipher: AES-128-ECB with zero padding, then a 2-byte HMAC-SHA256 over the ciphertext. */
object MeshCoreCipher {
    private const val MAC_SIZE = 2
    private const val AES_KEY_SIZE = 16

    /** `[MAC 2][ciphertext]` for [plain], keyed with the 32-byte shared [secret]. */
    fun encryptThenMac(secret: ByteString, plain: ByteArray): ByteString {
        val cipher = Aes128.encryptEcb(secret.substring(0, AES_KEY_SIZE).toByteArray(), plain)
        requireNotNull(cipher) { "nothing to encrypt" }
        val bytes = cipher.toByteString()
        return (bytes.hmacSha256(secret).substring(0, MAC_SIZE).toByteArray() + cipher).toByteString()
    }

    /** The plaintext of `[MAC 2][ciphertext]`, zero padding included, or null when the MAC does not match. */
    @Suppress("ReturnCount")
    fun macThenDecrypt(secret: ByteString, data: ByteString): ByteArray? {
        if (data.size < MAC_SIZE + Aes128.BLOCK_SIZE) return null
        val cipher = data.substring(MAC_SIZE)
        if (cipher.size % Aes128.BLOCK_SIZE != 0) return null
        if (cipher.hmacSha256(secret).substring(0, MAC_SIZE) != data.substring(0, MAC_SIZE)) return null
        return Aes128.decryptEcb(secret.substring(0, AES_KEY_SIZE).toByteArray(), cipher.toByteArray())
    }
}
