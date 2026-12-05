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

import okio.Buffer
import okio.ByteString

/**
 * MeshCore TRACE: a direct frame whose payload is `[tag LE32][auth LE32][flags][hashes]`. Each repeater whose hash is
 * next in line appends the SNR it heard the frame with (a signed byte, dB × 4) to the frame's path and sends it on, so
 * the path grows from empty to one SNR per hash. The low two bits of `flags` give the hash width: 1, 2, 4 or 8 bytes.
 */
object MeshCoreTrace {
    const val PAYLOAD_TYPE = 0x09
    private const val ROUTE_DIRECT = 2
    private const val HEADER_SIZE = 9
    private const val MAX_FLAGS_SIZE = 3

    /** Hash widths a TRACE can carry. */
    val HASH_SIZES = listOf(1, 2, 4, 8)

    /** Most hashes one TRACE takes: every hop adds an SNR byte to a path of at most 63. */
    const val MAX_HOPS = 63

    /**
     * The frame for a trace along [hashes], which must all be one of [HASH_SIZES] bytes wide. Null for an empty or
     * mixed path, an unsupported width or more than [MAX_HOPS] hashes.
     */
    @Suppress("ReturnCount")
    fun frame(tag: Long, hashes: List<ByteString>): ByteString? {
        val size = hashes.firstOrNull()?.size ?: return null
        val sizeCode = HASH_SIZES.indexOf(size)
        if (sizeCode < 0 || hashes.size > MAX_HOPS || hashes.any { it.size != size }) return null
        if (HEADER_SIZE + size * hashes.size > MESHCORE_MAX_PAYLOAD) return null
        val buffer =
            Buffer()
                .writeByte((PAYLOAD_TYPE shl 2) or ROUTE_DIRECT)
                .writeByte(0)
                .writeIntLe(tag.toInt())
                .writeIntLe(0)
                .writeByte(sizeCode)
        hashes.forEach { buffer.write(it) }
        return buffer.readByteString()
    }

    /** [frame] read as a TRACE, or null when it is something else or cut short. */
    @Suppress("ReturnCount")
    fun read(frame: ByteString): MeshCoreTraceEcho? {
        val info = MeshCoreFrameParser.parse(frame) ?: return null
        if (info.payloadType != PAYLOAD_TYPE || info.payload.size < HEADER_SIZE) return null
        val payload = info.payload
        val tag = Buffer().write(payload.substring(0, TAG_SIZE)).readIntLe().toLong() and UINT32_MASK
        val size = 1 shl (payload[HEADER_SIZE - 1].toInt() and MAX_FLAGS_SIZE)
        val path = payload.substring(HEADER_SIZE)
        if (path.size % size != 0) return null
        val hashes = (0 until path.size / size).map { path.substring(it * size, (it + 1) * size) }
        // Every SNR is one byte, so the frame's path counts them whatever width its header claims.
        val snrs = info.pathHashes.flatMap { it.toByteArray().toList() }.map { it / SNR_SCALE }
        return MeshCoreTraceEcho(tag, size, hashes, snrs)
    }

    /**
     * A there-and-back path to the repeater with [publicKey], heard over [advertPath] (its advert's path, nearest to it
     * first): out along the reversed advert path, through the repeater, and home the way the advert came. Hashes wider
     * than 2 bytes are cut to 2 (a TRACE has no 3-byte width), which every repeater still matches as a prefix.
     */
    fun roundTrip(publicKey: ByteString, advertPath: List<ByteString>): List<ByteString> {
        val width = (advertPath.firstOrNull()?.size ?: 1).coerceAtMost(2)
        val back = advertPath.map { it.substring(0, width.coerceAtMost(it.size)) }
        return back.asReversed() + publicKey.substring(0, width) + back
    }

    private const val SNR_SCALE = 4f
    private const val TAG_SIZE = 4
    private const val UINT32_MASK = 0xFFFFFFFFL
}

/** A TRACE heard on the air: the hashes it follows and the SNRs gathered so far, one per hop already crossed. */
data class MeshCoreTraceEcho(val tag: Long, val hashSize: Int, val hashes: List<ByteString>, val snrs: List<Float>) {
    /** True once every hop has added its SNR, so this copy is the last one along the path. */
    val complete: Boolean
        get() = snrs.size >= hashes.size
}
