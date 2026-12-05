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
 * MeshCore node discovery: a zero-hop CONTROL frame (`0x0B`) that every repeater in direct range answers with its full
 * public key and the SNR it heard the request with. Only repeaters answer, at most 4 requests per 2 minutes each, and a
 * repeater set to hidden or with forwarding off stays quiet (MeshCore `RepeaterMesh::onControlDataRecv`).
 *
 * Request payload: `[0x80][type filter][tag LE32][since LE32]`. Answer payload: `[0x90 | node type][SNR × 4][tag
 * LE32][public key]`.
 */
object MeshCoreDiscover {
    const val PAYLOAD_TYPE = 0x0B
    private const val ROUTE_DIRECT = 2
    private const val ROUTE_TRANSPORT_DIRECT = 3
    private const val REQUEST = 0x80
    private const val RESPONSE = 0x90
    private const val KIND_MASK = 0xF0
    private const val NODE_TYPE_MASK = 0x0F
    private const val NODE_TYPE_REPEATER = 2
    private const val ANSWER_HEADER = 6
    private const val PREFIX_ONLY_SIZE = 8
    private const val SNR_SCALE = 4f
    private const val UINT32_MASK = 0xFFFFFFFFL

    /** The request that asks every repeater in direct range to answer with its full key; [tag] matches the answers. */
    fun request(tag: Long): ByteString = Buffer()
        .writeByte((PAYLOAD_TYPE shl 2) or ROUTE_DIRECT)
        .writeByte(0)
        .writeByte(REQUEST)
        .writeByte(1 shl NODE_TYPE_REPEATER)
        .writeIntLe(tag.toInt())
        .writeIntLe(0)
        .readByteString()

    /** [frame] read as a discovery answer, or null when it is anything else, relayed or cut short. */
    @Suppress("ReturnCount")
    fun readAnswer(frame: ByteString): MeshCoreDiscovered? {
        val info = MeshCoreFrameParser.parse(frame) ?: return null
        if (info.payloadType != PAYLOAD_TYPE || info.pathHashes.isNotEmpty()) return null
        if (info.routeType != ROUTE_DIRECT && info.routeType != ROUTE_TRANSPORT_DIRECT) return null
        val payload = info.payload
        if (payload.size < ANSWER_HEADER + PREFIX_ONLY_SIZE) return null
        val first = payload[0].toInt()
        if (first and KIND_MASK != RESPONSE) return null
        val tag = Buffer().write(payload.substring(2, ANSWER_HEADER)).readIntLe().toLong() and UINT32_MASK
        return MeshCoreDiscovered(
            tag = tag,
            nodeType = first and NODE_TYPE_MASK,
            snrThere = payload[1] / SNR_SCALE,
            publicKey = payload.substring(ANSWER_HEADER, minOf(payload.size, ANSWER_HEADER + MESHCORE_KEY_SIZE)),
        )
    }

    private const val MESHCORE_KEY_SIZE = 32
}

/** One answer to a [MeshCoreDiscover] request. */
data class MeshCoreDiscovered(
    val tag: Long,
    val nodeType: Int,
    /** SNR the repeater heard our request with, in dB. */
    val snrThere: Float,
    /** Its public key: 32 bytes, or the first 8 when it was asked for a prefix only. */
    val publicKey: ByteString,
)
