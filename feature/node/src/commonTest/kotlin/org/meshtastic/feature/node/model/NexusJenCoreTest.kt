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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NexusJenCoreTest {
    private val status =
        "JT JENCORE: ON relay=OFF path=3B reg=2\n adv=0/720min hybrid=ON (0x14B4)\n" +
            " rx=1204 dup=31 tx=0 contacts=17\n name=Jenny Roof alert=OFF block=t0p1d0"

    private fun reply(uuid: Long, time: Long, sender: Int, text: String) =
        NexusReply(uuid, time, sender, "n$sender", text)

    private fun exchange(uuid: Long, command: String, vararg replies: NexusReply) =
        NexusExchange(uuid, command, NexusTarget.Local, uuid, replies.toList())

    @Test
    fun theStatusIsReadOverItsFourLines() {
        val read = assertNotNull(parseJenCoreStatus("🟢 $status"))
        assertTrue(read.enabled)
        assertEquals(false, read.relay)
        assertEquals(3, read.pathBytes)
        assertEquals(2, read.regionCount)
        assertEquals(0, read.advertLocalMinutes)
        assertEquals(720, read.advertFloodMinutes)
        assertEquals("ON (0x14B4)", read.hybrid)
        assertEquals(true, read.hybridOn)
        assertEquals(1204L, read.received)
        assertEquals(31L, read.duplicates)
        assertEquals(0L, read.relayed)
        assertEquals(17, read.contacts)
        assertEquals("Jenny Roof", read.name)
        assertEquals(false, read.traceAlert)
        assertEquals(listOf(false, true, false), listOf(read.blockTrace, read.blockPing, read.blockDiscovery))
    }

    @Test
    fun aRadioWithoutHybridSyncHasNoSwitchForIt() {
        val read = assertNotNull(parseJenCoreStatus(status.replace("ON (0x14B4)", "N/A")))
        assertNull(read.hybridOn)
    }

    @Test
    fun theBurnerTailDoesNotBreakTheStatus() {
        assertEquals(true, parseJenCoreStatus("$status burner=1 route=ON")?.blockPing)
    }

    @Test
    fun otherJenCoreRepliesAreNotAStatus() {
        assertNull(parseJenCoreStatus("JT JENCORE: Relay ON (JenCore enabled)"))
        assertNull(parseJenCoreStatus("JT JENCORE: radio interface unavailable"))
        assertNull(parseJenCoreStatus("JT TIER: OFF main=SF11/NONE:0x00 sides=0 tx=0 txch=0"))
    }

    @Test
    fun regionsAreReadWithTheirHome() {
        val read = assertNotNull(parseJenCoreRegions("JT JENCORE: regions=2 home=madrid unscoped=ON | *madrid, cat"))
        assertEquals(listOf("madrid", "cat"), read.names)
        assertEquals("madrid", read.home)
        assertTrue(read.unscoped)
    }

    @Test
    fun noRegionsMeansNoHome() {
        val read = assertNotNull(parseJenCoreRegions("JT JENCORE: regions=0 home=none unscoped=OFF"))
        assertEquals(emptyList(), read.names)
        assertNull(read.home)
        assertEquals(false, read.unscoped)
    }

    @Test
    fun aRegionListCutShortIsNotRead() {
        assertNull(parseJenCoreRegions("JT JENCORE: regions=3 home=madrid unscoped=ON | *madrid, cat"))
    }

    @Test
    fun theIdentityIsReadWithItsKey() {
        val key = "0123456789abcdef".repeat(4)
        val read = assertNotNull(parseJenCoreIdentity("JT JENCORE: id=01234567 type=2 name=Jenny Roof\npub=$key"))
        assertEquals("01234567", read.id)
        assertEquals(2, read.nodeType)
        assertEquals("Jenny Roof", read.name)
        assertEquals(key, read.publicKey)
    }

    @Test
    fun floodLimitsAreRead() {
        assertEquals(
            JenCoreFloodLimits(64, 64, 8),
            parseJenCoreFloodLimits("JT JENCORE: flood_max=64 unscoped=64 advert=8"),
        )
        assertNull(parseJenCoreFloodLimits("JT JENCORE: usage: FLOODMAX <1-64 general> <1-64 unscoped> <1-64 advert>"))
    }

    @Test
    fun theNewestStatusPerNodeWinsAndOtherCommandsAreLeftOut() {
        val exchanges =
            listOf(
                exchange(1, "JC STATUS", reply(10, 100, 7, status)),
                exchange(2, "JENCORE STATUS", reply(11, 200, 7, status.replace("relay=OFF", "relay=ON"))),
                exchange(3, "INFO", reply(12, 300, 7, status.replace("path=3B", "path=1B"))),
            )
        val readings = jenCoreReadings(exchanges, NexusTarget.Local, ::parseJenCoreStatus)
        assertEquals(1, readings.size)
        assertEquals(true, readings.single().value.relay)
        assertEquals(3, readings.single().value.pathBytes)
        assertEquals(emptyList(), jenCoreReadings(exchanges, NexusTarget.Broadcast, ::parseJenCoreStatus))
    }

    @Test
    fun namesAreCheckedBeforeTheyAreSent() {
        assertEquals("madrid", jenCoreRegionNameOrNull(" #madrid "))
        assertNull(jenCoreRegionNameOrNull("two words"))
        assertNull(jenCoreRegionNameOrNull("#"))
        assertEquals("Roof", jenCoreAdvertNameOrNull(" Roof "))
        assertNull(jenCoreAdvertNameOrNull("x".repeat(32)))
        assertNull(jenCoreAdvertNameOrNull("ñ".repeat(16)))
    }

    @Test
    fun commandsAreWrittenTheWayTheFirmwareReadsThem() {
        assertEquals("JENCORE RELAY ON", JenCoreCommands.relay(true))
        assertEquals("JENCORE BLOCK DISC OFF", JenCoreCommands.block("DISC", false))
        assertEquals("JENCORE FLOODMAX 64 32 8", JenCoreCommands.floodMax(JenCoreFloodLimits(64, 32, 8)))
        assertEquals("JENCORE ADVERT LOCAL", JenCoreCommands.advertNow(flood = false))
        assertEquals("JENCORE REGION UNSCOPED ON", JenCoreCommands.unscoped(true))
        assertEquals("JENCORE CHANNELS ADD #madrid", JenCoreCommands.channelAdd(" #madrid "))
    }

    @Test
    fun aChangeIsFollowedByTheReadingThatShowsIt() {
        assertEquals(JenCoreCommands.STATUS, jenCoreRefreshFor(JenCoreCommands.enabled(false)))
        assertEquals(JenCoreCommands.STATUS, jenCoreRefreshFor(JenCoreCommands.relay(true)))
        assertEquals(JenCoreCommands.STATUS, jenCoreRefreshFor(JenCoreCommands.advertInterval(0, 720)))
        assertEquals(JenCoreCommands.REGIONS, jenCoreRefreshFor(JenCoreCommands.regionAdd("madrid")))
        assertEquals(JenCoreCommands.REGIONS, jenCoreRefreshFor(JenCoreCommands.REGIONS_OFF))
        assertEquals(JenCoreCommands.FLOOD, jenCoreRefreshFor(JenCoreCommands.floodMax(JenCoreFloodLimits(64, 64, 8))))
        listOf(
            JenCoreCommands.STATUS,
            JenCoreCommands.REGIONS,
            JenCoreCommands.FLOOD,
            JenCoreCommands.IDENTITY,
            JenCoreCommands.SAVE,
            JenCoreCommands.CHANNELS_SEED,
            JenCoreCommands.channelAdd("#madrid"),
            JenCoreCommands.advertNow(flood = true),
            JenCoreCommands.advertNow(flood = false),
        )
            .forEach { assertNull(jenCoreRefreshFor(it), it) }
    }

    @Test
    fun theOxiCoreStatusIsReadWithItsBridge() {
        val text =
            "OM OXICORE: OFF relay=ON path=3B reg=0\n adv=0/0min hybrid=ON (0x14B4) bridge=OFF\n" +
                " rx=0 dup=0 tx=0 contacts=0\n name=OxiMesh alert=OFF block=t0p0d0"
        for (label in listOf("OXICORE", "JENCORE")) {
            val read = assertNotNull(parseJenCoreStatus("🔴 " + text.replace("OXICORE", label)))
            assertEquals("ON (0x14B4)", read.hybrid)
            assertEquals(false, read.bridge)
            assertEquals("OxiMesh", read.name)
        }
        assertNull(parseJenCoreStatus(status)?.bridge)
    }

    @Test
    fun advertTypeAndTagAreRead() {
        assertEquals(
            JenCoreAdvertType.AUTO,
            parseJenCoreAdvertType("OM OXICORE: AdvType = AUTO (by the Meshtastic role)"),
        )
        assertEquals(JenCoreAdvertType.REPEATER, parseJenCoreAdvertType("OM JENCORE: AdvType = REPEATER"))
        assertNull(parseJenCoreAdvertType("OM OXICORE: ADVTYPE must be AUTO, COMPANION or REPEATER"))
        assertEquals(
            JenCoreAdvertTag(true, "OxiCore 0.3.0"),
            parseJenCoreAdvertTag("OM OXICORE: AdvTag = ON (0x4F30: OxiCore 0.3.0 in the adverts)"),
        )
        assertEquals(JenCoreAdvertTag(false, null), parseJenCoreAdvertTag("OM OXICORE: AdvTag = OFF"))
        assertEquals(JenCoreCommands.STATUS, jenCoreRefreshFor(JenCoreCommands.bridge(true)))
        assertNull(jenCoreRefreshFor(JenCoreCommands.advertType(JenCoreAdvertType.COMPANION)))
    }
}
