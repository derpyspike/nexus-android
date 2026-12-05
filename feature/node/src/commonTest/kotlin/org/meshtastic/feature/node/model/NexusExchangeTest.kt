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
import org.meshtastic.core.model.MessageStatus
import org.meshtastic.core.model.Node
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NexusExchangeTest {
    private val us = 0x11
    private val them = 0xdefc895b.toInt()

    private var nextId = 1

    private fun message(text: String, at: Long, from: Int = us, replyId: Int? = null): Message {
        val id = nextId++
        return Message(
            uuid = id.toLong(),
            receivedTime = at,
            node = Node.createFallback(from, "Node"),
            text = text,
            fromLocal = from == us,
            time = "",
            read = true,
            status = MessageStatus.RECEIVED,
            routingError = 0,
            packetId = id,
            emojis = emptyList(),
            snr = null,
            rssi = null,
            hopsAway = 0,
            replyId = replyId,
        )
    }

    @Test
    fun parsesEveryDispatchForm() {
        assertEquals(NexusTarget.Local to "JC STATUS", parseNexusCommand("/nexus-local JC STATUS"))
        assertEquals(NexusTarget.Device(them) to "rssi", parseNexusCommand("/nexus-device !defc895b rssi"))
        assertEquals(NexusTarget.Broadcast to "HEXDROPS", parseNexusCommand("/JT HEXDROPS"))
        assertEquals(NexusTarget.Broadcast to "INFO", parseNexusCommand("/nexus-node JNT1 INFO"))
    }

    @Test
    fun ordinaryTextIsNotACommand() {
        assertNull(parseNexusCommand("hello /nexus INFO"))
        assertNull(parseNexusCommand("/nexus"))
        assertNull(parseNexusCommand("/nexus-device nothex INFO"))
        assertNull(parseNexusCommand("/nexus-device !defc895b"))
    }

    @Test
    fun replyLinesKeepAllTheirText() {
        val text =
            "JT FEATURES: 0x0000000000000010\nRAW_TUNNEL_TO_PHONE:          ON\n-- 2 entries --\nJT: Paging help..."
        val lines = parseNexusReplyLines(text)
        assertEquals(
            listOf(
                NexusReplyLine.Field("JT FEATURES", "0x0000000000000010"),
                NexusReplyLine.Field("RAW_TUNNEL_TO_PHONE", "ON"),
                NexusReplyLine.Text("-- 2 entries --"),
                NexusReplyLine.Field("JT", "Paging help..."),
            ),
            lines,
        )
    }

    @Test
    fun aLongLabelStaysFreeText() {
        val line = "This sentence happens to contain a colon somewhere far along: yes"
        assertEquals(listOf(NexusReplyLine.Text(line)), parseNexusReplyLines(line))
    }

    @Test
    fun aReplyJoinsTheCommandItQuotes() {
        val first = message("/nexus-device !defc895b rssi", at = 1_000)
        val second = message("/nexus-device !defc895b info", at = 2_000)
        val answer = message("JT RSSI: -90", at = 3_000, from = them, replyId = first.packetId)
        val exchanges = buildNexusExchanges(listOf(answer, second, first))
        assertEquals(listOf("info", "rssi"), exchanges.map { it.command })
        assertTrue(exchanges[0].replies.isEmpty())
        assertEquals(listOf("JT RSSI: -90"), exchanges[1].replies.map { it.text })
    }

    @Test
    fun anUnquotedPageJoinsTheNewestCommandInsideTheWindow() {
        val command = message("/nexus-device !defc895b stats", at = 0)
        val page1 = message("JT: Paging stats...", at = 5_000, from = them, replyId = command.packetId)
        val page2 = message("uptime 5d", at = 5_000 + NEXUS_REPLY_WINDOW_MS, from = them)
        val late = message("good morning", at = 5_000 + 3 * NEXUS_REPLY_WINDOW_MS, from = them)
        val replies = buildNexusExchanges(listOf(command, page1, page2, late)).single().replies
        assertEquals(listOf("JT: Paging stats...", "uptime 5d"), replies.map { it.text })
    }

    @Test
    fun onlyTheTargetCanAnswer() {
        val device = message("/nexus-device !defc895b info", at = 0)
        val stranger = message("JT INFO: other", at = 1_000, from = 0x22)
        val local = message("/nexus-local JC STATUS", at = 2_000)
        val radio = message("JC: enabled", at = 3_000, from = us)
        val exchanges = buildNexusExchanges(listOf(device, stranger, local, radio))
        assertEquals(listOf("JC: enabled"), exchanges[0].replies.map { it.text })
        assertTrue(exchanges[0].isJenCore)
        assertTrue(exchanges[1].replies.isEmpty())
    }

    @Test
    fun everyNodeCanAnswerABroadcast() {
        val command = message("/nexus HEXDROPS", at = 0)
        val one = message("JT HEXDROPS: 0x1", at = 1_000, from = them, replyId = command.packetId)
        val two = message("JT HEXDROPS: 0x2", at = 2_000, from = 0x22, replyId = command.packetId)
        assertEquals(
            listOf(them, 0x22),
            buildNexusExchanges(listOf(command, one, two)).single().replies.map { it.senderNum },
        )
    }

    @Test
    fun pagesAreSortedAndGapsReported() {
        val command = message("/nexus-device !defc895b help", at = 0)
        val intro = message("JT: Paging help...", at = 1_000, from = them, replyId = command.packetId)
        val four = message("P4: d", at = 2_000, from = them, replyId = command.packetId)
        val one = message("P1: JT Help:", at = 3_000, from = them, replyId = command.packetId)
        val again = message("P1: JT Help:", at = 3_500, from = them, replyId = command.packetId)
        val two = message("P2: b", at = 4_000, from = them, replyId = command.packetId)
        val answer = buildNexusExchanges(listOf(command, intro, four, one, again, two)).single().answers.single()
        assertEquals(listOf(null, 1, 2, 4), answer.replies.map { it.page })
        assertEquals(listOf("JT: Paging help...", "JT Help:", "b", "d"), answer.replies.map { it.body })
        assertEquals("P4: d", answer.replies.last().text)
        assertEquals(listOf(3), answer.missingPages)
    }

    @Test
    fun aLineThatOnlyLooksNumberedIsNotAPage() {
        val reply = NexusReply(1, 0, them, "n", "PWR: 3.3V")
        assertNull(reply.page)
        assertEquals("PWR: 3.3V", reply.body)
    }
}
