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

/** One node's packet count on one channel. */
data class ChannelTraffic(val channel: Int, val encrypted: Boolean, val nodeNum: Int, val count: Int)

/** Packets received from one node on one port. */
data class PortTraffic(val portNum: Int, val count: Int)

/** One node's packet count on one port, used by the all-nodes port traffic screen. */
data class PortTrafficByNode(val portNum: Int, val nodeNum: Int, val count: Int)

/**
 * Radio-received packets last transmitted by the node whose number ends in [relayNode]. Signal figures describe the
 * link from that transmitter to us; each is null when no packet in the group carried the reading.
 */
data class RelayNodeTraffic(
    val relayNode: Int,
    val count: Int,
    /** Packets that arrived with no hop used, so the transmitter is also the original sender. */
    val directCount: Int,
    val avgRssi: Double?,
    val minRssi: Int?,
    val maxRssi: Int?,
    val avgSnr: Double?,
    val minSnr: Float?,
    val maxSnr: Float?,
    val avgFrequencyError: Double?,
    val minFrequencyError: Float?,
    val maxFrequencyError: Float?,
    val lastHeard: Long,
)

/** Zero-hop packets from [nodeNum] carrying [relayNode]: proof that this node transmits under that relay byte. */
data class RelayDirectSender(val relayNode: Int, val nodeNum: Int, val count: Int)
