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

import kotlin.test.Test
import kotlin.test.assertEquals

class NodePacketCountersTest {

    @Test
    fun `counts packets and derives a rate inside the window`() {
        val first = Node(num = 1).recordReceivedPacket(nowSeconds = 100)
        val second = first.recordReceivedPacket(nowSeconds = 200)

        assertEquals(2, second.packetCount)
        assertEquals(packetDayStart(100), second.packetWindowStart)
        assertEquals(2, second.packetWindowCount)
        assertEquals(2, second.packetCountToday(nowSeconds = 200))
    }

    @Test
    fun `rate decays to zero after the window`() {
        val node = Node(num = 1).recordReceivedPacket(nowSeconds = 100)

        assertEquals(0, node.packetCountToday(nowSeconds = 100 + PACKET_DAY_SECONDS))
    }

    @Test
    fun `a packet after the window starts a new window without losing the total`() {
        val old = Node(num = 1, packetCount = 7, packetWindowStart = 100, packetWindowCount = 7)
        val next = old.recordReceivedPacket(nowSeconds = 100 + PACKET_DAY_SECONDS)

        assertEquals(8, next.packetCount)
        assertEquals(packetDayStart(100 + PACKET_DAY_SECONDS), next.packetWindowStart)
        assertEquals(1, next.packetWindowCount)
    }

    @Test
    fun `clock moving backwards starts a new window`() {
        val old = Node(num = 1, packetCount = 7, packetWindowStart = 100, packetWindowCount = 7)
        val next = old.recordReceivedPacket(nowSeconds = 50)

        assertEquals(8, next.packetCount)
        assertEquals(packetDayStart(50), next.packetWindowStart)
        assertEquals(1, next.packetWindowCount)
        assertEquals(1, next.packetCountToday(nowSeconds = 40))
    }
}
