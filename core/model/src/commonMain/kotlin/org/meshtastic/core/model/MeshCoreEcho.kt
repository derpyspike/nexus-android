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
import kotlin.math.abs

/**
 * One MeshCore channel message as the raw tunnel heard it, every copy counted. The path, route, region and signal are
 * the first copy's, which is the one the radio bridged into the chat; [longestPath] is the longest any copy took.
 */
data class MeshCoreEcho(
    val channel: String,
    val sender: String?,
    val text: String,
    /** When the first copy arrived, in epoch milliseconds. */
    val firstHeard: Long,
    val copies: Int,
    val routeType: Int,
    val hashSize: Int,
    /** Every hash of the first copy's path, oldest hop first; nothing is cut off as in the bridged metadata. */
    val path: List<ByteString>,
    val longestPath: Int,
    val regionName: String?,
    val rssi: Int?,
    val snr: Float?,
)

/** Raw channel messages by their text, to find the one behind a bridged JC message. */
class MeshCoreEchoes(private val byText: Map<String, List<MeshCoreEcho>>) {
    /**
     * The echo of a bridged message reading [text] that arrived at [receivedMillis], or null when the raw tunnel heard
     * none within [WINDOW_MILLIS]. The bridged text is the part after `"name: "`, which is what the echo keeps too.
     */
    fun find(text: String, receivedMillis: Long): MeshCoreEcho? = byText[text.trim()]
        ?.filter { abs(it.firstHeard - receivedMillis) <= WINDOW_MILLIS }
        ?.minByOrNull { abs(it.firstHeard - receivedMillis) }

    companion object {
        /** How far apart the bridged message and its raw frame may arrive and still be taken as the same message. */
        const val WINDOW_MILLIS = 120_000L
        private const val PAYLOAD_GRP_TXT = 0x05

        val EMPTY = MeshCoreEchoes(emptyMap())

        /** Decodes every channel message in [packets] with [channels] and folds copies of one message together. */
        fun from(
            packets: List<RawTunnelPacket>,
            channels: List<MeshCoreChannel>,
            regions: List<MeshCoreRegion> = MESHCORE_KNOWN_REGIONS,
        ): MeshCoreEchoes {
            val decoded =
                packets
                    .asSequence()
                    .filter { it.kind == RawTunnelKind.MESHCORE && it.meshCore?.payloadType == PAYLOAD_GRP_TXT }
                    .mapNotNull { packet ->
                        val info = packet.meshCore ?: return@mapNotNull null
                        decodeMeshCoreGroupText(info.payload, channels)?.let { Triple(packet, info, it) }
                    }
                    .toList()
            val echoes =
                decoded
                    // Copies of one message share the sender's timestamp and text; only their paths differ.
                    .groupBy { (_, _, text) -> text }
                    .values
                    .map { copies ->
                        val sorted = copies.sortedBy { it.first.receivedDate }
                        val (first, info, text) = sorted.first()
                        MeshCoreEcho(
                            channel = text.channel,
                            sender = text.sender,
                            text = text.text,
                            firstHeard = first.receivedDate,
                            copies = sorted.size,
                            routeType = info.routeType,
                            hashSize = info.pathHashSize,
                            path = info.pathHashes,
                            longestPath = sorted.maxOf { it.second.pathHashes.size },
                            regionName = info.detectRegion(regions)?.name,
                            rssi = first.rssi,
                            snr = first.snr,
                        )
                    }
            return MeshCoreEchoes(echoes.groupBy { it.text.trim() })
        }
    }
}
