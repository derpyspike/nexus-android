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
package org.meshtastic.feature.node.model

import org.meshtastic.core.model.Message
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.proto.User
import kotlin.test.Test
import kotlin.test.assertEquals

class NexusChannelSendersTest {
    private fun node(num: Int, long: String = "", short: String = "", lastHeard: Int = 0) = Node(
        num = num,
        user =
        User.Builder()
            .also {
                it.id = NodeAddress.numToDefaultId(num)
                it.long_name = long
                it.short_name = short
            }
            .build(),
        lastHeard = lastHeard,
    )

    private fun message(node: Node, time: Long, fromLocal: Boolean = false) = Message(
        uuid = time,
        receivedTime = time,
        node = node,
        text = "x",
        fromLocal = fromLocal,
        time = "",
        read = true,
        status = null,
        routingError = 0,
        packetId = 0,
        emojis = emptyList(),
        snr = null,
        rssi = null,
        hopsAway = 0,
        replyId = null,
    )

    @Test
    fun `senders are listed once each and most recent first and without us`() {
        val us = node(1)
        val a = node(2)
        val b = node(3)
        val senders =
            nexusChannelSenders(
                listOf(
                    message(a, 10),
                    message(b, 20),
                    message(a, 30),
                    message(us, 40),
                    message(node(9), 50, fromLocal = true),
                ),
                ourNodeNum = 1,
            )
        assertEquals(listOf(2, 3), senders.map { it.num })
    }

    @Test
    fun `search matches name and short name and id from two letters on`() {
        val nodes =
            listOf(node(0x0a1b2c3d, "Roof North", "RN", 5), node(0x11, "Garden", "GD", 9), node(0x12, "Shed", "SH", 1))
        assertEquals(listOf(0x0a1b2c3d), searchNodes(nodes, "roof").map { it.num })
        assertEquals(listOf(0x11), searchNodes(nodes, "gd").map { it.num })
        assertEquals(listOf(0x0a1b2c3d), searchNodes(nodes, "!0a1b").map { it.num })
        assertEquals(emptyList(), searchNodes(nodes, "r"))
        // Most recently heard first: both ids contain "0000".
        assertEquals(listOf(0x11, 0x12), searchNodes(nodes, "0000").map { it.num })
    }
}
