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
            NexusTierOverrides(
                2,
                listOf(NexusTierChannelOverride(1, "Madrid", 7), NexusTierChannelOverride(3, "?", 6)),
            ),
            parseNexusTierOverrides("JT TIER: TXCHANNEL 2 | ch1(Madrid)=SF7, ch3(?)=SF6"),
        )
        assertEquals(NexusTierOverrides(0, emptyList()), parseNexusTierOverrides("JT TIER: TXCHANNEL 0"))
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

    // ---------- OxiMesh: one line per tier. The texts are from crates/oximesh-nexus/src/commands/radio/tier.rs
    // ----------

    private val bridged =
        "OM TIER: ON [OK]\nmain=SF5/TRIPLESHARED:0x12\nsides=3 tx=2 mctx=3 txch=0\n1:SF6/MESHTASTIC:0x2B\n" +
            "2:SF7/MESHTASTIC:0x2B\n3:SF8/MESHCORE:0x12/CR8\nMT BRIDGE 6-7\nMC BRIDGE 5-8"

    @Test
    fun theOxiMeshTableIsReadOverItsLines() {
        val status = table("🔒 $bridged")
        assertTrue(status.enabled && status.valid && status.extended)
        assertEquals(false, status.cut)
        assertEquals(NexusTierDetector(5, NexusTierProtocol.TRIPLESHARED, 0x12), status.main)
        assertEquals(NexusTierDetector(8, NexusTierProtocol.MESHCORE, 0x12, codingRate = 8), status.sides[2])
        assertEquals(2, status.txSlot)
        assertEquals(3, status.meshCoreTx)
        assertEquals(
            mapOf(
                NexusTierNetwork.MESHTASTIC to NexusTierRelay(NexusTierRelayMode.BRIDGE, 6, 7, active = true),
                NexusTierNetwork.MESHCORE to NexusTierRelay(NexusTierRelayMode.BRIDGE, 5, 8, active = true),
            ),
            status.relays,
        )
        assertEquals(listOf(0, 1, 2), status.tiersFor(NexusTierNetwork.MESHTASTIC).map { it.first })
        assertEquals(listOf(0, 3), status.tiersFor(NexusTierNetwork.MESHCORE).map { it.first })
    }

    @Test
    fun transmitOnMainPowerAndAnUnusedSplitAreRead() {
        val status =
            table(
                "OM TIER: ON [OK]\nmain=SF5/TRIPLESHARED:0x1B/CR5/-9dBm\nsides=1 tx=main mctx=main txch=1\n" +
                    "1:SF6/MESHTASTIC:0x2B/22dBm\nMC SPLIT 5-8(no tier)",
            )
        assertTrue(status.txOnMain)
        assertEquals(0, status.txSlot)
        assertEquals(0, status.meshCoreTx)
        assertEquals(5, status.main.codingRate)
        assertEquals(-9, status.main.powerDbm)
        assertNull(status.sides[0].codingRate)
        assertEquals(22, status.sides[0].powerDbm)
        assertEquals(false, status.relays.getValue(NexusTierNetwork.MESHCORE).active)
    }

    @Test
    fun anOxiMeshTableThatIsOffOrRejectedKeepsItsState() {
        val off = table("OM TIER: OFF\nmain=SF11/NONE:0x00\nsides=0 tx=0 txch=0")
        assertEquals(false, off.enabled)
        assertNull(off.verdict)
        val bad =
            table(
                "OM TIER: ON [SF spread must be <= 4]\nmain=SF7/MESHTASTIC:0x2B\nsides=1 tx=1 txch=0\n1:SF12/RNODE:0x12",
            )
        assertEquals("SF spread must be <= 4", bad.verdict)
        assertNull(parseNexusTierStatus("OM TIER: OFF (side detectors cleared; main LoRa config unchanged)."))
        assertNull(parseNexusTierStatus("OM TIER: ON [OK]\nmain=SF5/RNODE:0x12\nsides=2 tx=1 txch=0\n1:SF6/RNODE:0x12"))
    }

    @Test
    fun aFullMessageIsMarkedAsPossiblyCut() {
        val full =
            "🔴 OM TIER: ON [OK]\nmain=SF5/TRIPLESHARED:0x12/CR12/22dBm\nsides=3 tx=main mctx=3 txch=1\n" +
                "1:SF6/MESHTASTIC:0x2B/CR12/22dBm\n2:SF7/MESHTASTIC:0x2B/CR12/22dBm\n3:SF8/MESHCORE:0x12/CR12/22dBm\n" +
                "MT BRIDGE 6-7\nMC BRIDGE 5-8"
        assertTrue(full.encodeToByteArray().size > 199)
        val status = table(full.encodeToByteArray().copyOf(199).decodeToString())
        assertTrue(status.cut)
        assertEquals(3, status.sides.size)
        assertNull(status.relays[NexusTierNetwork.MESHCORE])
    }

    @Test
    fun oxiMeshChannelOverridesAreReadAndMissingOnesCounted() {
        val read = parseNexusTierOverrides("OM TIER: TXCHANNEL 2\nch1(Madrid)=SF7\nch3(?)=SF6")
        assertEquals(listOf(1, 3), read?.entries?.map { it.channel })
        assertEquals(0, read?.unread)
        assertEquals(1, parseNexusTierOverrides("OM TIER: TXCHANNEL 2\nch1(Madrid)=SF7\nch3(Va")?.unread)
    }

    @Test
    fun oxiMeshTierCommands() {
        assertEquals("SAVE", NexusTierCommands.SAVE)
        assertEquals("TIER CR MAIN 12", NexusTierCommands.codingRate(0, 12))
        assertEquals("TIER CR 3 OFF", NexusTierCommands.codingRate(3, null))
        assertEquals("TIER PWR 2 -9", NexusTierCommands.power(2, -9))
        assertEquals("TIER MCTX MAIN", NexusTierCommands.meshCoreTx(0))
        assertEquals("TIER MCTX AUTO", NexusTierCommands.meshCoreTx(null))
        val split = NexusTierCommands.relay(NexusTierNetwork.MESHTASTIC, NexusTierRelayMode.SPLIT, 6, 7)
        assertEquals("TIER SPLIT MT 6 7", split)
        assertEquals("TIER SPLIT MC OFF", NexusTierCommands.relayOff(NexusTierNetwork.MESHCORE))
    }
}
