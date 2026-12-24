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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NexusTeleDiaTest {
    private val full =
        "JT TELEDIA ON: TEMP 10 (52), CHUTIL 5 (104) (min; today's samples in brackets); " +
            "temperature from the sensor; send " +
            "03:07 (+day before), port PRIVATE; clock OK; last send daily: day -1, 812 B, 4 messages; " +
            "parts tx 8 rx 3"

    private fun status(reply: String) = assertIs<NexusTeleDiaAnswer.Status>(parseNexusTeleDiaStatus(reply)).status

    @Test
    fun theWholeStatusIsRead() {
        val status = status(full)
        assertTrue(status.enabled)
        assertEquals(
            listOf(
                NexusTeleDiaInterval(NexusTeleDiaSeries.TEMP, 10, 52),
                NexusTeleDiaInterval(NexusTeleDiaSeries.CHUTIL, 5, 104),
            ),
            status.intervals,
        )
        assertEquals(NexusTeleDiaSource.SENSOR, status.source)
        assertEquals(3 * 60 + 7, status.sendMinute)
        assertEquals(true, status.repeat)
        assertEquals(true, status.privatePort)
        assertEquals(true, status.clockSet)
        assertEquals("daily: day -1, 812 B, 4 messages", status.lastSend)
        assertEquals(8L, status.partsSent)
        assertEquals(3L, status.partsReceived)
        assertTrue(status.complete)
    }

    @Test
    fun aStatusCutAtTwoHundredBytesKeepsWhatArrived() {
        val status = status(full.take(199))
        assertEquals(2, status.intervals.size)
        assertEquals(true, status.privatePort)
        assertEquals(true, status.clockSet)
        assertNull(status.lastSend)
        assertNull(status.partsSent)
        assertFalse(status.complete)
    }

    @Test
    fun anOffNodeWithoutPsramOrClock() {
        val status =
            status(
                "JT TELEDIA OFF: all OFF (min; today's samples in brackets); NO PSRAM, cannot sample; send 03:00, " +
                    "port TEXT; clock NOT SET; last send never; parts tx 0 rx 0",
            )
        assertFalse(status.enabled)
        assertTrue(status.intervals.isEmpty())
        assertEquals(NexusTeleDiaSource.NO_PSRAM, status.source)
        assertEquals(false, status.repeat)
        assertEquals(false, status.privatePort)
        assertEquals(false, status.clockSet)
        assertEquals("never", status.lastSend)
    }

    @Test
    fun otherRepliesAreNotAStatus() {
        assertNull(parseNexusTeleDiaStatus("JT TELEDIA: TEMP 10, INA 5 (min, saved)"))
        assertNull(parseNexusTeleDiaStatus("JT TELEDIA REPEAT ON: the daily send carries yesterday and the day before"))
        assertNull(parseNexusTeleDiaStatus("JT TELEDIA ON: TEMP 10 (52), CHU"))
        assertNull(parseNexusTeleDiaStatus("JT TIER: applied"))
        assertEquals(
            NexusTeleDiaAnswer.NotInFirmware,
            parseNexusTeleDiaStatus(
                "JT TELEDIA: not in this firmware (sampling needs an ESP32 with PSRAM). " +
                    "Parts are still relayed and logged.",
            ),
        )
    }

    @Test
    fun theNewestStatusPerNodeWins() {
        val off = "JT TELEDIA OFF: all OFF (min; today's samples in brackets); send 03:00, port TEXT"
        val exchanges =
            listOf(
                exchange(3, "TELEDIA", NexusReply(30, 300, 1, "A", off)),
                exchange(2, "TIER STATUS", NexusReply(20, 200, 1, "A", full)),
                exchange(1, "TELEDIA", NexusReply(10, 100, 1, "A", full)),
            )
        val reading = nexusTeleDiaReadings(exchanges, NexusTarget.Local).single()
        assertEquals(300, reading.time)
        assertFalse(assertIs<NexusTeleDiaAnswer.Status>(reading.answer).status.enabled)
        assertTrue(nexusTeleDiaReadings(exchanges, NexusTarget.Broadcast).isEmpty())
    }

    @Test
    fun commandsAndTimes() {
        assertEquals("TELEDIA TEMP 10", NexusTeleDiaCommands.interval(NexusTeleDiaSeries.TEMP, 10))
        assertEquals("TELEDIA MWH2 OFF", NexusTeleDiaCommands.interval(NexusTeleDiaSeries.MWH2, null))
        assertEquals("TELEDIA TIME 03:05", NexusTeleDiaCommands.time(185))
        assertEquals("TELEDIA REPEAT OFF", NexusTeleDiaCommands.repeat(false))
        assertEquals("TELEDIA PORT PRIVATE", NexusTeleDiaCommands.port(true))
        assertEquals("TELEDIA SEND 4", NexusTeleDiaCommands.sendDay(4))
        assertEquals(185, parseNexusTeleDiaTime(" 3:05 "))
        assertEquals(22 * 60, parseNexusTeleDiaTime("22"))
        assertNull(parseNexusTeleDiaTime("24:00"))
        assertNull(parseNexusTeleDiaTime("3:70"))
        assertNull(parseNexusTeleDiaTime("3:"))
        assertNull(parseNexusTeleDiaInterval("0"))
        assertEquals(1440, parseNexusTeleDiaInterval("1440"))
        // Node 0x1234 = 4660, 4660 % 20 = 0; node 4667 sends 7 minutes later.
        assertEquals(180, nexusTeleDiaBaseMinute(187, 4667))
        assertEquals(1435, nexusTeleDiaBaseMinute(2, 4667))
    }

    private fun exchange(uuid: Long, command: String, vararg replies: NexusReply) =
        NexusExchange(uuid, command, NexusTarget.Local, uuid, replies.toList())
}
