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
package org.meshtastic.feature.messaging

import org.meshtastic.core.model.AckInfo
import org.meshtastic.core.model.Message
import org.meshtastic.core.model.MessageStatus
import org.meshtastic.core.model.Node
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AckSummaryTest {

    private fun message(
        status: MessageStatus,
        acks: List<AckInfo> = listOf(AckInfo(relayNode = 0x42)),
        fromLocal: Boolean = true,
    ) = Message(
        uuid = 1L,
        receivedTime = 0L,
        node = Node.createFallback(1, "Node"),
        text = "hello",
        fromLocal = fromLocal,
        time = "now",
        read = false,
        status = status,
        routingError = 0,
        packetId = 1,
        emojis = emptyList(),
        snr = 0f,
        rssi = 0,
        hopsAway = 0,
        replyId = null,
        acks = acks,
    )

    @Test
    fun `a relayed message shows the repeated-by summary`() {
        assertTrue(message(MessageStatus.DELIVERED).showsRepeatedBy())
    }

    @Test
    fun `a failed message keeps its failure status even though a relay acked it`() {
        assertFalse(message(MessageStatus.ERROR).showsRepeatedBy())
    }

    @Test
    fun `a message without acks or from someone else shows its plain status`() {
        assertFalse(message(MessageStatus.DELIVERED, acks = emptyList()).showsRepeatedBy())
        assertFalse(message(MessageStatus.DELIVERED, fromLocal = false).showsRepeatedBy())
    }
}
