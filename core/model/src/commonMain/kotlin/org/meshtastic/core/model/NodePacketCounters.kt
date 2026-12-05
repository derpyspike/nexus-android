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

/** Length of one packet-stats day. The count resets at UTC midnight. */
const val PACKET_DAY_SECONDS: Int = 86_400

/** The UTC day start containing [nowSeconds]. */
fun packetDayStart(nowSeconds: Int): Int = nowSeconds - (nowSeconds % PACKET_DAY_SECONDS)

/** Counts one received packet from this node, resetting the daily count at the UTC day boundary. */
fun Node.recordReceivedPacket(nowSeconds: Int): Node {
    val dayStart = packetDayStart(nowSeconds)
    val restart = packetWindowStart != dayStart
    return copy(
        packetCount = if (packetCount == Long.MAX_VALUE) packetCount else packetCount + 1,
        packetWindowStart = dayStart,
        packetWindowCount = if (restart) 1 else packetWindowCount + 1,
    )
}

/** Packets received from this node today; zero once the stored window is from an earlier day. */
fun Node.packetCountToday(nowSeconds: Int): Int =
    if (packetWindowStart == packetDayStart(nowSeconds)) packetWindowCount else 0
