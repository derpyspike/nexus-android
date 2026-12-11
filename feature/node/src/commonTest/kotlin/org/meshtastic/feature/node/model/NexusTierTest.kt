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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NexusTierTest {
    private val madrid =
        "JT TIER: ON main=SF5/RNODE:0x12 sides=3 tx=2 txch=1 | 1:SF6/MESHTASTIC:0x2B | 2:SF7/MESHTASTIC:0x2B | " +
            "3:SF8/MESHCORE:0x12 [OK]"

    private fun table(reply: String) = assertIs<NexusTierAnswer.Table>(parseNexusTierStatus(reply)).status

    private fun exchange(uuid: Long, command: String, vararg replies: NexusReply) =
        NexusExchange(uuid, command, NexusTarget.Local, uuid, replies.toList())

    @Test
    fun theMadridTableIsReadWithItsTransmitSide() {
        val status = table("🟢 $madrid")
        assertTrue(status.enabled)
        assertEquals(NexusTierDetector(5, NexusTierProtocol.RNODE, 0x12), status.main)
        assertEquals(listOf(6, 7, 8), status.sides.map { it.spreadingFactor })
        assertEquals(NexusTierProtocol.MESHCORE, status.sides[2].protocol)
        assertEquals(2, status.txSlot)
        assertEquals(1, status.channelOverrides)
        assertTrue(status.valid)
        assertEquals(listOf(1, 2), status.meshtasticSides)
    }

    @Test
    fun aRejectedTableKeepsTheFirmwareReason() {
        val status =
            table(
                "JT TIER: ON main=SF7/MESHTASTIC:0x2B sides=1 tx=1 txch=0 | 1:SF12/MESHTASTIC:0x2B [SF spread must be <= 4]",
            )
        assertEquals("SF spread must be <= 4", status.verdict)
        assertEquals(false, status.valid)
    }

    @Test
    fun anEmptyTableThatIsOffHasNoVerdictAndAnUnknownMain() {
        val status = table("JT TIER: OFF main=SF11/NONE:0x00 sides=0 tx=0 txch=0")
        assertEquals(false, status.enabled)
        assertNull(status.main.protocol)
        assertNull(status.verdict)
        assertTrue(status.sides.isEmpty())
    }

    @Test
    fun aCutReplyAndOtherTextAreNotATable() {
        assertNull(parseNexusTierStatus("JT TIER: ON main=SF5/RNODE:0x12 sides=3 tx=2 txch=0 | 1:SF6/MESHTASTIC:0x2B"))
        assertNull(parseNexusTierStatus("JT TIER: applied"))
        assertNull(parseNexusTierStatus("JT FEATURES: 0x10"))
        assertEquals(NexusTierAnswer.NoRadio, parseNexusTierStatus("JT TIER: LR2021 interface unavailable"))
    }

    @Test
    fun channelOverridesAreListedAndAnEmptyListIsEmpty() {
        assertEquals(
            listOf(NexusTierChannelOverride(1, "Madrid", 7), NexusTierChannelOverride(3, "?", 6)),
            parseNexusTierOverrides("JT TIER: TXCHANNEL 2 | ch1(Madrid)=SF7, ch3(?)=SF6"),
        )
        assertEquals(emptyList(), parseNexusTierOverrides("JT TIER: TXCHANNEL 0"))
        assertNull(parseNexusTierOverrides(madrid))
    }

    @Test
    fun theNewestTablePerNodeWinsAndOtherCommandsAreIgnored() {
        val exchanges =
            listOf(
                exchange(
                    3,
                    "TIER STATUS",
                    NexusReply(30, 300, 1, "A", "JT TIER: OFF main=SF5/RNODE:0x12 sides=0 tx=0 txch=0"),
                ),
                exchange(2, "FEATURES", NexusReply(20, 200, 1, "A", madrid)),
                exchange(1, "TIER STATUS", NexusReply(10, 100, 1, "A", madrid)),
            )
        val reading = nexusTierReadings(exchanges, NexusTarget.Local).single()
        assertEquals(300, reading.time)
        assertEquals(false, assertIs<NexusTierAnswer.Table>(reading.answer).status.enabled)
        assertTrue(nexusTierReadings(exchanges, NexusTarget.Broadcast).isEmpty())
    }

    @Test
    fun commandsAreWrittenTheWayTheFirmwareReadsThem() {
        assertEquals("TIER MAIN RNODE 0x12", NexusTierCommands.main(NexusTierProtocol.RNODE, 0x12))
        assertEquals(
            "TIER SIDE 2 7 TRIPLESHARED 0x1B",
            NexusTierCommands.side(2, 7, NexusTierProtocol.TRIPLESHARED, 0x1B),
        )
        assertEquals("TIER SIDE 3 OFF", NexusTierCommands.sideOff(3))
        assertEquals("TIER TX 2", NexusTierCommands.tx(2))
        assertEquals("TIER TXCHANNEL Madrid 1", NexusTierCommands.txChannel(" Madrid ", 1))
        assertEquals("TIER TXCHANNEL 4 OFF", NexusTierCommands.txChannel("4", null))
    }

    @Test
    fun syncwordsAreOneNonZeroByte() {
        assertEquals(0x2B, parseNexusSyncword("0x2b"))
        assertEquals(0x12, parseNexusSyncword(" 12 "))
        assertNull(parseNexusSyncword("0"))
        assertNull(parseNexusSyncword("100"))
        assertNull(parseNexusSyncword("zz"))
        assertEquals("0x05", formatNexusSyncword(5))
    }

    @Test
    fun aSideIsCheckedAgainstTheTableLikeTheFirmwareDoes() {
        val status = table(madrid)
        assertNull(nexusTierSideProblem(status, 2, 7))
        assertEquals(NexusTierSideProblem.NOT_ABOVE_MAIN, nexusTierSideProblem(status, 1, 5))
        assertEquals(NexusTierSideProblem.DUPLICATE, nexusTierSideProblem(status, 1, 7))
        assertEquals(NexusTierSideProblem.SPREAD, nexusTierSideProblem(status, 3, 10))
        assertNull(nexusTierSideProblem(status, 3, 9))
        val one = status.copy(sides = status.sides.take(1))
        assertEquals(NexusTierSideProblem.OUT_OF_ORDER, nexusTierSideProblem(one, 3, 8))
        assertNull(nexusTierSideProblem(one, 2, 8))
    }
}
