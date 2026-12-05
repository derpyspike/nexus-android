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
package org.meshtastic.feature.node.jencore

import okio.ByteString
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.encodeRawTunnelChunks
import org.meshtastic.core.repository.PacketHandler
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.ToRadio

/** Hands MeshCore frames to the connected radio as JRAW packets; the radio sends them on air as they are (RAW mode). */
class RawFrameSender(private val packetHandler: PacketHandler) {
    private var sequence = 0

    /** False when the frame is too long for the tunnel or the radio did not take every chunk. */
    fun send(frame: ByteString): Boolean {
        sequence = sequence % MAX_SEQUENCE + 1
        val chunks = encodeRawTunnelChunks(RawTunnelKind.MESHCORE, sequence, frame)
        if (chunks.isEmpty()) return false
        return chunks.all { chunk ->
            val packet = MeshPacket.Builder().also { it.encrypted = chunk }.build()
            packetHandler.trySendToRadio(ToRadio.Builder().also { it.packet = packet }.build())
        }
    }

    private companion object {
        const val MAX_SEQUENCE = 255
    }
}
