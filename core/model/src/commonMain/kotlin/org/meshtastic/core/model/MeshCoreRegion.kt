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
package org.meshtastic.core.model

import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

/**
 * A MeshCore region (flood scope) whose key anyone can work out: SHA-256 over `#name`, first 16 bytes. A scoped flood
 * carries a transport code made from that key, which is how the app tells the region without being told.
 */
data class MeshCoreRegion(val name: String, val key: ByteString) {
    /**
     * The transport code a node in this region puts on a frame: the first two bytes of HMAC-SHA256 over the payload
     * type and the payload, little-endian, with 0000 and FFFF kept back (MeshCore `TransportKey::calcTransportCode`).
     */
    fun transportCode(payloadType: Int, payload: ByteString): Int {
        val mac = (byteArrayOf(payloadType.toByte()) + payload.toByteArray()).toByteString().hmacSha256(key)
        val code = (mac[0].toInt() and BYTE_MASK) or ((mac[1].toInt() and BYTE_MASK) shl BITS)
        return when (code) {
            0 -> 1
            CODE_MAX -> CODE_MAX - 1
            else -> code
        }
    }

    companion object {
        private const val KEY_SIZE = 16
        private const val BYTE_MASK = 0xFF
        private const val BITS = 8
        private const val CODE_MAX = 0xFFFF

        /** A public region; [name] may be given with or without its `#`. */
        fun hashtag(name: String): MeshCoreRegion {
            val tag = if (name.startsWith("#")) name else "#$name"
            return MeshCoreRegion(tag, tag.encodeUtf8().sha256().substring(0, KEY_SIZE))
        }
    }
}

/** Regions the app checks every scoped flood against. */
val MESHCORE_KNOWN_REGIONS: List<MeshCoreRegion> =
    listOf("es", "es-centro", "de", "de-sued", "europe").map(MeshCoreRegion::hashtag)

/**
 * The known region whose code this frame carries, or null for a frame with no transport codes, code 0 (unscoped) or a
 * region the app has no key for.
 */
fun MeshCoreFrameInfo.detectRegion(regions: List<MeshCoreRegion> = MESHCORE_KNOWN_REGIONS): MeshCoreRegion? {
    val code = transportCode?.takeIf { it != 0 } ?: return null
    return regions.firstOrNull { it.transportCode(payloadType, payload) == code }
}
