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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RawModeTest {
    @Test
    fun `reads RAW from the FEATURES status`() {
        val on = "🟢 JT FEATURES: 0x0000000000000010\nOPAQUE:off PKI:off DISABLE_AGC_RESET:off RAW:ON\nLATEBASE:off"
        val off = "JT FEATURES: 0x0000000000000021\nOPAQUE:ON PKI:off DISABLE_AGC_RESET:off RAW:off"

        assertEquals(RawMode.ON, parseRawMode(on))
        assertEquals(RawMode.OFF, parseRawMode(off))
    }

    @Test
    fun `reads RAW from a change reply and from clearing everything`() {
        assertEquals(RawMode.ON, parseRawMode("JT FEATURES: RAW_TUNNEL_TO_PHONE ON (mask=0x0000000000000010)"))
        assertEquals(RawMode.OFF, parseRawMode("JT FEATURES: off (mask=0x0)"))
    }

    @Test
    fun `error replies say nothing about RAW`() {
        assertNull(parseRawMode("JT FEATURES: bad hex '0xZZ'"))
        assertNull(parseRawMode("JT FEATURES: unknown name 'RAWW' (try OPAQUE / PKI / AGC / RAW)"))
        assertNull(parseRawMode("JT JENCORE: ON relay=ON"))
    }

    @Test
    fun `the newest local FEATURES answer wins`() {
        val older = exchange(1, "FEATURES", NexusTarget.Local, reply(time = 100, text = "JT FEATURES: 0x10"))
        val newer = exchange(2, "FEATURES", NexusTarget.Local, reply(time = 200, text = "JT FEATURES: 0x0"))
        val otherNode = exchange(3, "FEATURES", NexusTarget.Device(7), reply(time = 300, text = "JT FEATURES: 0x10"))
        val otherCommand = exchange(4, "JC STATUS", NexusTarget.Local, reply(time = 400, text = "JT FEATURES: 0x10"))

        assertEquals(
            RawModeReading(RawMode.OFF, 200),
            latestLocalRawMode(listOf(otherCommand, otherNode, newer, older)),
        )
        assertNull(latestLocalRawMode(listOf(otherNode, otherCommand)))
    }

    @Test
    fun `quiet means no frame within fifteen minutes`() {
        assertTrue(rawFramesQuiet(lastRawFrameTime = null, now = 0))
        assertFalse(rawFramesQuiet(lastRawFrameTime = 1_000, now = 1_000 + RAW_QUIET_MILLIS))
        assertTrue(rawFramesQuiet(lastRawFrameTime = 1_000, now = 1_001 + RAW_QUIET_MILLIS))
    }

    private fun reply(time: Long, text: String) =
        NexusReply(uuid = time, time = time, senderNum = 1, senderName = "me", text = text)

    private fun exchange(uuid: Long, command: String, target: NexusTarget, vararg replies: NexusReply) =
        NexusExchange(uuid = uuid, command = command, target = target, sentAt = uuid, replies = replies.toList())
}
