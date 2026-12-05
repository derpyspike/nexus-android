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

package org.meshtastic.core.data.manager

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.PacketDiagnostics
import org.meshtastic.core.model.RawTunnelFrame
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.parseRawTunnelChunk
import org.meshtastic.core.model.util.rxTimeOrNull
import org.meshtastic.core.model.util.snrOrNull
import org.meshtastic.proto.MeshPacket

/** Reassembles the one- or two-chunk JRAW frames firmware forwards on a MeshPacket's encrypted field. */
class RawTunnelAssembler {
    sealed interface Result {
        /** Not a JRAW packet; the caller should keep the ordinary encrypted-packet path. */
        data object NotRaw : Result

        /** A JRAW chunk was accepted but the frame is not complete yet. */
        data object Incomplete : Result

        data class Complete(val frame: RawTunnelFrame) : Result
    }

    private class Partial(val count: Int, val receivedAt: Long = nowMillis) {
        val chunks = arrayOfNulls<ByteString>(count)
        var lastUpdate = receivedAt
        var rssi: Int? = null
        var snr: Float? = null
        var frequencyError: Float? = null
        var codingRate: Int? = null
        var sfTier: Int? = null
        var fromNum: Int = 0
        var channel: Int = 0
        var rxTimeMillis: Long = receivedAt

        fun complete(): ByteString? {
            val present = chunks.map { it ?: return null }
            return present.fold(ByteString.EMPTY) { acc, bytes -> acc + bytes }
        }
    }

    private val mutex = Mutex()
    private val partials = mutableMapOf<Pair<RawTunnelKind, Int>, Partial>()

    /**
     * [myNodeNum] is the connected radio. The firmware builds every tunnel packet itself with `from` set to its own
     * node number and `to` set to broadcast (nexus-firmware `NexusRawTunnel.cpp`), so anything else carrying the JRAW
     * magic was received over the air from another node and is ordinary undecryptable traffic, not a tunnel frame.
     * Without this check any node on the mesh could plant frames, and forged ADVERT contacts, in the packet log.
     */
    @Suppress("ReturnCount")
    suspend fun accept(packet: MeshPacket, diagnostics: PacketDiagnostics?, myNodeNum: Int): Result {
        if (packet.from != myNodeNum || packet.to != NodeAddress.NODENUM_BROADCAST) return Result.NotRaw
        val chunk = parseRawTunnelChunk(packet.encrypted) ?: return Result.NotRaw
        mutex.withLock {
            val now = nowMillis
            partials.entries.removeAll { (_, value) -> now - value.lastUpdate > REASSEMBLY_TIMEOUT_MS }
            if (chunk.count == 1) {
                return Result.Complete(
                    RawTunnelFrame(
                        kind = chunk.kind,
                        sequence = chunk.sequence,
                        frame = chunk.bytes,
                        receivedDate = packet.receivedDate(),
                        rssi = packet.rx_rssi,
                        snr = packet.snrOrNull(),
                        frequencyError = diagnostics?.frequencyError,
                        codingRate = diagnostics?.codingRate,
                        sfTier = diagnostics?.sfTier,
                        fromNum = packet.from,
                        channel = packet.channel,
                    ),
                )
            }

            val key = chunk.kind to chunk.sequence
            val partial = partials.getOrPut(key) { Partial(chunk.count) }
            partial.lastUpdate = now
            partial.chunks[chunk.index] = chunk.bytes
            partial.rssi = packet.rx_rssi
            partial.snr = packet.snrOrNull()
            partial.frequencyError = diagnostics?.frequencyError
            partial.codingRate = diagnostics?.codingRate
            partial.sfTier = diagnostics?.sfTier
            partial.fromNum = packet.from
            partial.channel = packet.channel
            partial.rxTimeMillis = packet.receivedDate()
            val complete = partial.complete()
            if (complete == null) return Result.Incomplete

            partials.remove(key)
            return Result.Complete(
                RawTunnelFrame(
                    kind = chunk.kind,
                    sequence = chunk.sequence,
                    frame = complete,
                    receivedDate = partial.rxTimeMillis,
                    rssi = partial.rssi,
                    snr = partial.snr,
                    frequencyError = partial.frequencyError,
                    codingRate = partial.codingRate,
                    sfTier = partial.sfTier,
                    fromNum = partial.fromNum,
                    channel = partial.channel,
                ),
            )
        }
    }

    private fun MeshPacket.receivedDate(): Long = rxTimeOrNull()?.toLong()?.times(1000L) ?: nowMillis

    private companion object {
        const val REASSEMBLY_TIMEOUT_MS = 5_000L
    }
}

private operator fun ByteString.plus(other: ByteString): ByteString =
    (toByteArray() + other.toByteArray()).toByteString()
