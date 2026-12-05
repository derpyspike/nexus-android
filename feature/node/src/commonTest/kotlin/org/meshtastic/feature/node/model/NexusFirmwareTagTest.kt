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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** OxiMesh answers the Nexus commands with `OM` where Nexus writes `JT`; the reply texts below are from its source. */
class NexusFirmwareTagTest {
    private fun answer(vararg texts: String): NexusAnswer {
        val replies = texts.mapIndexed { index, text -> NexusReply(index.toLong(), 1000L + index, 7, "N7", text) }
        return NexusAnswer(7, "N7", replies, emptyList())
    }

    @Test
    fun `the tag after the status mark is read as JT and nothing else changes`() {
        assertEquals("🔴 JT UPTIME: 0d 0h 1m 2s", "🔴 OM UPTIME: 0d 0h 1m 2s".withNexusTag())
        assertEquals("JT: Nexus vault saved and verified.", "OM: Nexus vault saved and verified.".withNexusTag())
        assertEquals("JT JT Ignores:\n[0] !43dcd467 (Uxie)", "OM OM Ignores:\n[0] !43dcd467 (Uxie)".withNexusTag())
        assertEquals("JT VERSION: 2.8.301", "JT VERSION: 2.8.301".withNexusTag())
        assertEquals("OMEGA: OM", "OMEGA: OM".withNexusTag(), "a word that only starts with OM is not the tag")
        assertEquals("ID,RSSI OM", "ID,RSSI OM".withNexusTag())
    }

    @Test
    fun `the firmware is told apart by the first tagged line`() {
        assertEquals(NexusFirmware.OXIMESH, answer("🔒 OM UPTIME: 0d 1h 1m 40s").firmware)
        assertEquals(NexusFirmware.NEXUS, answer("🟢 JT UPTIME: 0d 1h 1m 40s").firmware)
        assertEquals(NexusFirmware.OXIMESH, answer("P2: !00000003:C ", "P1: OM Favorites:\n!0a1b2c3d:AAAA ").firmware)
        assertNull(answer("P2: 001ff:BBBB").firmware)
    }

    @Test
    fun `OxiMesh replies feed the same parsers`() {
        assertEquals(RawMode.ON, parseRawMode("🔴 OM FEATURES: RAW_TUNNEL_TO_PHONE ON (mask=0x10)"))
        assertEquals(RawMode.OFF, parseRawMode("OM FEATURES: off (mask=0x0)"))
        assertEquals(0x10L, parseNexusMask(NexusMaskKind.FEATURES, "🔴 OM FEATURES: 0x10"))

        val lines = answer("🔴 OM VERSION: 2.8.2-OxiMesh_0.9.1\n", "OM UPTIME: 0d 1h 1m 40s").assembled().lines
        assertEquals("2.8.2-OxiMesh_0.9.1", parseVersion(lines))
        assertEquals(3_700L, parseUptime(lines))
        assertEquals(
            listOf("roofnode", "Madrid"),
            parseGroups(answer("OM Groups: [roofnode] [Madrid] [] []").assembled().lines),
        )
    }

    @Test
    fun `an OxiMesh favourites list pages in like a Nexus one`() {
        val list =
            parseNodeList(
                NexusNodeListKind.FAVOURITES,
                answer("🟢 OM: Paging favorites to mesh...", "P1: OM Favorites:\n!dead7cf0:Vulp \n").assembled(),
            )

        assertTrue(list.complete)
        assertEquals(listOf(0xdead7cf0.toInt()), list.entries.map { it.num })
    }

    @Test
    fun `the text shown keeps the OM tag as it arrived`() {
        val assembled = answer("🔴 OM UPTIME: 0d 0h 1m 2s").assembled()

        assertEquals("🔴 OM UPTIME: 0d 0h 1m 2s", assembled.text)
    }
}
