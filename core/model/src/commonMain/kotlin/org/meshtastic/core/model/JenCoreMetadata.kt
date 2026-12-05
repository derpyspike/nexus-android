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
@file:Suppress("MagicNumber", "ReturnCount")

package org.meshtastic.core.model

import okio.ByteString

enum class JenCoreRouteType {
    TRANSPORT_FLOOD,
    FLOOD,
    DIRECT,
    TRANSPORT_DIRECT,
}

enum class JenCorePayloadType(val code: Int) {
    GRP_TXT(0x05),
    TXT_MSG(0x02),
    ACK(0x03),
    PATH(0x08),
    ADVERT(0x04),
    OTHER(-1),
}

/**
 * The Nexus/JenCore metadata carried on an ordinary [MeshPacket] (raw tags 65-67).
 *
 * [flags] is null for a normal Meshtastic packet. The path is a tail of whole public-key prefixes, oldest first; the
 * last hash is the immediate relay. A short path is normal, and [pathTruncated] says the firmware dropped older hops.
 */
data class JenCoreMetadata(val flags: Int, val relayNode: Int? = null, val path: ByteString? = null) {
    val isJenCore: Boolean
        get() = flags and FLAG_IS_JENCORE != 0

    val regionScoped: Boolean
        get() = flags and FLAG_REGION_SCOPED != 0

    val pathTruncated: Boolean
        get() = flags and FLAG_PATH_TRUNCATED != 0

    val routeType: JenCoreRouteType
        get() =
            when ((flags shr ROUTE_SHIFT) and TWO_BITS) {
                0 -> JenCoreRouteType.TRANSPORT_FLOOD
                1 -> JenCoreRouteType.FLOOD
                2 -> JenCoreRouteType.DIRECT
                else -> JenCoreRouteType.TRANSPORT_DIRECT
            }

    val payloadCode: Int
        get() = (flags shr PAYLOAD_SHIFT) and PAYLOAD_MASK

    val payloadType: JenCorePayloadType
        get() = JenCorePayloadType.entries.firstOrNull { it.code == payloadCode } ?: JenCorePayloadType.OTHER

    /** Hash width in bytes: 1, 2 or 3 (`1B`/`2B`/`3B`). */
    val hashSize: Int
        get() = ((flags shr HASH_SIZE_SHIFT) and TWO_BITS) + 1

    /** Node's configured region slot, or null for none/unscoped/unmatched (value 7). */
    val regionIndex: Int?
        get() = (flags shr REGION_SHIFT).let { (it and REGION_MASK).takeIf { index -> index != REGION_NONE } }

    /** Whole public-key prefixes still present in the tail, oldest first. */
    fun hashes(): List<ByteString> {
        val data = path ?: return emptyList()
        if (data.size < hashSize) return emptyList()
        return (0 until data.size step hashSize).mapNotNull { start ->
            val end = (start + hashSize).coerceAtMost(data.size)
            data.substring(start, end).takeIf { it.size == hashSize }
        }
    }

    /** Hops still present in [path]; compare with `hop_start - hop_limit` for the full distance. */
    val pathHops: Int
        get() = hashes().size

    /** The immediate relay's hash, or null when the path is empty. */
    val relayHash: ByteString?
        get() = hashes().lastOrNull()

    private companion object {
        const val FLAG_IS_JENCORE = 0x0001
        const val FLAG_REGION_SCOPED = 0x0002
        const val FLAG_PATH_TRUNCATED = 0x0004
        const val ROUTE_SHIFT = 3
        const val PAYLOAD_SHIFT = 5
        const val PAYLOAD_MASK = 0x0F
        const val HASH_SIZE_SHIFT = 9
        const val REGION_SHIFT = 11
        const val REGION_MASK = 0x07
        const val REGION_NONE = 7
        const val TWO_BITS = 0x03
    }
}

/** Builds metadata only when the firmware sent `jc_flags`; a normal Meshtastic packet returns null. */
fun jenCoreMetadata(flags: Int?, relayNode: Int?, path: ByteString?): JenCoreMetadata? = flags?.let {
    JenCoreMetadata(flags = it, relayNode = relayNode, path = path)
}
