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

class NexusMaskTest {
    private val them = 0xdefc895b.toInt()

    private fun bitsOf(mask: Long) = (0 until Long.SIZE_BITS).filter { mask.hasBit(it) }

    @Test
    fun theLastHexDigitHoldsTheLowestBits() {
        // TRACEROUTE is bit 4, TEXT bit 21, TELE_DEVICE bit 32: the firmware prints the high half first.
        val mask = parseNexusMask(NexusMaskKind.DROPS, "JT HEXDROPS: 0x0000000100200010")
        assertEquals(listOf(4, 21, 32), bitsOf(mask!!))
        assertEquals(1L, parseNexusMask(NexusMaskKind.OUT_DROPS, "JT HEXOUTDROPS: 0x0000000000000001"))
    }

    @Test
    fun aShortMaskIsTheSameNumber() {
        assertEquals(0x10L, parseNexusMask(NexusMaskKind.FEATURES, "JT FEATURES: 0x10"))
        assertEquals(0x10L, parseNexusMask(NexusMaskKind.FEATURES, "JT FEATURES: 0x0000000000000010"))
    }

    @Test
    fun theTopBitSurvivesTheRoundTrip() {
        val mask = parseNexusMask(NexusMaskKind.FEATURES, "JT FEATURES: 0x8000000000000001")!!
        assertEquals(listOf(0, 63), bitsOf(mask))
        assertEquals("8000000000000001", formatNexusMask(mask))
    }

    @Test
    fun theMaskIsFoundAmongOtherLines() {
        val reply =
            "JT FEATURES: 0x0000000000000012\nFORWARD_OPAQUE_TO_PHONE:      off\nRAW_TUNNEL_TO_PHONE:          ON"
        assertEquals(0x12L, parseNexusMask(NexusMaskKind.FEATURES, reply))
    }

    @Test
    fun theSetAcknowledgementIsAReadingToo() {
        assertEquals(0x200000L, parseNexusMask(NexusMaskKind.DROPS, "JT: Drops updated to 0x0000000000200000"))
        assertEquals(0x3L, parseNexusMask(NexusMaskKind.OUT_DROPS, "JT: Output Drops updated to 0x0000000000000003"))
    }

    @Test
    fun theSignatureStatusEmojiInFrontIsSkipped() {
        listOf("🔴", "🟢", "🟠", "🔒", "⚠️").forEach { mark ->
            val listed = "$mark JT FEATURES: 0x0000000000000010\nLATEBASE: off"
            assertEquals(0x10L, parseNexusMask(NexusMaskKind.FEATURES, listed))
            assertEquals(0x21L, parseNexusMask(NexusMaskKind.DROPS, "$mark JT HEXDROPS: 0x0000000000000021"))
            assertEquals(0x4L, parseNexusMask(NexusMaskKind.DROPS, "$mark JT: Drops updated to 0x0000000000000004"))
        }
    }

    @Test
    fun aWordInFrontIsNotSkipped() {
        assertNull(parseNexusMask(NexusMaskKind.FEATURES, "old JT FEATURES: 0x10"))
        assertNull(parseNexusMask(NexusMaskKind.FEATURES, "🔴 🔴 JT FEATURES: 0x10"))
        assertNull(parseNexusMask(NexusMaskKind.FEATURES, "🔴JT FEATURES: 0x10"))
    }

    @Test
    fun anythingElseIsNotAMask() {
        assertNull(parseNexusMask(NexusMaskKind.FEATURES, "JT FEATURES: RAW_TUNNEL ON (mask=0x0000000000000010)"))
        assertNull(parseNexusMask(NexusMaskKind.FEATURES, "JT FEATURES: bad hex 'zz'"))
        assertNull(parseNexusMask(NexusMaskKind.DROPS, "JT HEXDROPS: 0x12 and more"))
        assertNull(parseNexusMask(NexusMaskKind.DROPS, "JT HEXDROPS: 0x00000000000000001"))
        assertNull(parseNexusMask(NexusMaskKind.DROPS, "JT HEXDROPS: 12"))
        assertNull(parseNexusMask(NexusMaskKind.DROPS, "HEXDROPS: 0x12"))
        assertNull(parseNexusMask(NexusMaskKind.DROPS, "JT HEXOUTDROPS: 0x12"))
        assertNull(parseNexusMask(NexusMaskKind.OUT_DROPS, "JT: Drops updated to 0x12"))
    }

    @Test
    fun writeCommandsCarryTheWholeMask() {
        assertEquals("SETHEX 0x0000000000200010", NexusMaskKind.DROPS.writeCommand(0x200010L))
        assertEquals("SETHEXOUT 0x0000000000000001", NexusMaskKind.OUT_DROPS.writeCommand(1L))
        assertEquals("FEATURES 0x0000000000000010", NexusMaskKind.FEATURES.writeCommand(0x10L))
    }

    @Test
    fun everyWrittenMaskReadsBackTheSame() {
        listOf(0L, 1L, 0x10L, 1L shl 48, -1L, Long.MIN_VALUE).forEach { mask ->
            NexusMaskKind.entries.forEach { kind ->
                val echoed = kind.replyLabels.first() + " 0x" + formatNexusMask(mask)
                assertEquals(mask, parseNexusMask(kind, echoed))
            }
        }
    }

    @Test
    fun bitNumbersMatchTheFirmware() {
        val drops = NexusMaskKind.DROPS.bits.associate { it.name to it.bit }
        assertEquals(0, drops["NODEINFO"])
        assertEquals(17, drops["FAV_BYPASS"])
        assertEquals(21, drops["TEXT"])
        assertEquals(36, drops["NO_MQTT"])
        assertEquals(42, drops["RL_NODEINFO"])
        assertEquals(48, drops["BR_POSITION"])
        assertFalse(40 in drops.values || 41 in drops.values)
        assertEquals(drops.size, drops.values.toSet().size)
        assertEquals(4, NexusMaskKind.FEATURES.bits.single { it.name == "RAW_TUNNEL_TO_PHONE" }.bit)
        assertEquals(3, NexusMaskKind.FEATURES.bits.single { it.name == "LATEBASE" }.bit)
        assertEquals(5, NexusMaskKind.OUT_DROPS.bits.single { it.name == "ROUTING" }.bit)
    }

    @Test
    fun aSetBitWithoutANameIsKept() {
        val mask = (1L shl 40) or 1L
        val bits = NexusMaskKind.DROPS.bitsFor(mask)
        assertEquals(NexusBitGroup.UNKNOWN, bits.single { it.bit == 40 }.group)
        assertEquals(mask, mask.withBit(4, true).withBit(4, false))
    }

    @Test
    fun changesListOnlyWhatDiffers() {
        val changes = nexusMaskChanges(NexusMaskKind.DROPS, from = 0x10L, to = 0x200000L)
        assertEquals(listOf("TRACEROUTE" to false, "TEXT" to true), changes.map { it.bit.name to it.enabled })
        assertTrue(changes.single { it.enabled }.bit.risky)
        assertTrue(nexusMaskChanges(NexusMaskKind.DROPS, from = 0x10L, to = 0x10L).isEmpty())
    }

    @Test
    fun aBlindWriteListsTheBitsItSets() {
        val changes = nexusMaskChanges(NexusMaskKind.FEATURES, from = null, to = 0x11L)
        assertEquals(listOf("FORWARD_OPAQUE_TO_PHONE", "RAW_TUNNEL_TO_PHONE"), changes.map { it.bit.name })
        assertTrue(changes.all { it.enabled })
    }

    @Test
    fun readingsKeepTheNewestMaskPerNodeForTheTarget() {
        fun reply(sender: Int, text: String, time: Long) = NexusReply(time, time, sender, "n$sender", text)
        val broadcast =
            NexusExchange(
                uuid = 1,
                command = "HEXDROPS",
                target = NexusTarget.Broadcast,
                sentAt = 0,
                replies = listOf(reply(them, "JT HEXDROPS: 0x1", 10), reply(7, "JT HEXDROPS: 0x2", 20)),
            )
        val later =
            NexusExchange(
                uuid = 2,
                command = "SETHEX 0x0000000000000004",
                target = NexusTarget.Broadcast,
                sentAt = 30,
                replies = listOf(reply(7, "P1: JT: Drops updated to 0x0000000000000004", 40)),
            )
        val other = broadcast.copy(uuid = 3, target = NexusTarget.Device(them))
        val wrongKind =
            broadcast.copy(uuid = 4, command = "FEATURES", replies = listOf(reply(9, "JT FEATURES: 0x1", 50)))
        val readings =
            nexusMaskReadings(listOf(wrongKind, later, broadcast, other), NexusTarget.Broadcast, NexusMaskKind.DROPS)
        assertEquals(listOf(7 to 4L, them to 1L), readings.map { it.senderNum to it.mask })
    }

    @Test
    fun targetsBuildTheirDispatchPrefix() {
        assertEquals("/nexus-local", NexusTarget.Local.dispatchPrefix())
        assertEquals("/nexus-device !defc895b", NexusTarget.Device(them).dispatchPrefix())
        assertEquals("/nexus-group roof", NexusTarget.Group("roof").dispatchPrefix())
        assertEquals("/nexus", NexusTarget.Broadcast.dispatchPrefix())
        assertEquals(NexusTarget.Group("roof") to "HEXDROPS", parseNexusCommand("/nexus-group roof HEXDROPS"))
    }

    @Test
    fun groupNamesFitTheFirmwareSlot() {
        assertEquals("roof", nexusGroupNameOrNull(" roof "))
        assertNull(nexusGroupNameOrNull(""))
        assertNull(nexusGroupNameOrNull("two words"))
        assertNull(nexusGroupNameOrNull("ninechars"))
    }
}
