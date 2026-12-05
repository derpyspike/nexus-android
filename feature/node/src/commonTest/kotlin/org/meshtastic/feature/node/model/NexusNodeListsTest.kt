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

class NexusNodeListsTest {
    private fun answer(vararg texts: String, missing: List<Int> = emptyList()): NexusAssembledAnswer {
        val replies = texts.mapIndexed { index, text -> NexusReply(index.toLong(), 1000L + index, 7, "N7", text) }
        return NexusAnswer(7, "N7", replies, missing).assembled()
    }

    @Test
    fun `entries cut by a page boundary are whole again when both pages arrived`() {
        val list =
            parseNodeList(
                NexusNodeListKind.FAVOURITES,
                answer(
                    "🟢 JT: Paging favorites to mesh...",
                    "P2: 001ff:BBBB !00000003:C ",
                    "P1: JT Favorites:\n!0a1b2c3d:AAAA !000",
                ),
            )
        assertEquals(
            listOf(NexusNodeEntry(0x0a1b2c3d, "AAAA"), NexusNodeEntry(0x1ff, "BBBB"), NexusNodeEntry(3, "C")),
            list.entries,
        )
        assertTrue(list.started && list.complete)
    }

    @Test
    fun `an id cut by a lost page is left out and the list is marked incomplete`() {
        val list =
            parseNodeList(
                NexusNodeListKind.IGNORED,
                answer("P1: JT Ignored:\n!0a1b2c3d:AAAA !000", "P3: 0005:EEEE !00000006:F ", missing = listOf(2)),
            )
        // "!000" and "0005:" are halves of ids whose other halves are gone.
        assertEquals(listOf(0x0a1b2c3d, 6), list.entries.map { it.num })
        assertTrue(list.started)
        assertTrue(!list.complete)
    }

    @Test
    fun `without the first page an empty result is not an empty list`() {
        val nothing = parseNodeList(NexusNodeListKind.IGNORED, answer("🟢 JT: Paging ignored to mesh..."))
        assertTrue(nothing.entries.isEmpty() && !nothing.started && !nothing.complete)
        val empty = parseNodeList(NexusNodeListKind.IGNORED, answer("P1: JT Ignored:\n"))
        assertTrue(empty.entries.isEmpty() && empty.started && empty.complete)
        // The right first page for another list does not count.
        assertTrue(!parseNodeList(NexusNodeListKind.FAVOURITES, answer("P1: JT Ignored:\n")).started)
    }

    @Test
    fun `a short name with a space or none at all still gives the id`() {
        val entries = parseNodeRun("JT Favorites:\n!00000001:A B !00000002: !00000003:🦊 ")
        assertEquals(listOf(1, 2, 3), entries.map { it.num })
        assertEquals(listOf("A B", "", "🦊"), entries.map { it.name })
        // The zero id is no node.
        assertTrue(parseNodeRun("!00000000:X ").isEmpty())
    }

    @Test
    fun `the Nexus ignore list is read line by line and checked against its announced size`() {
        val list =
            parseNodeList(
                NexusNodeListKind.NEXUS_IGNORE,
                answer(
                    "JT: Paging ignore list (2 nodes)...",
                    "P1: JT JT Ignores:\n[0] !0a1b2c3d (AAAA)\n[1] !00000002 (???)\n",
                ),
            )
        assertEquals(listOf(NexusNodeEntry(0x0a1b2c3d, "AAAA"), NexusNodeEntry(2, "")), list.entries)
        assertTrue(list.complete)

        val short =
            parseNodeList(
                NexusNodeListKind.NEXUS_IGNORE,
                answer("JT: Paging ignore list (3 nodes)...", "P1: JT JT Ignores:\n[0] !0a1b2c3d (AAAA)\n[1] !0000"),
            )
        // The last line had no line end, so it is not read, and two of three is not complete.
        assertEquals(1, short.entries.size)
        assertTrue(!short.complete)
    }

    @Test
    fun `an empty Nexus ignore list says so`() {
        val list =
            parseNodeList(
                NexusNodeListKind.NEXUS_IGNORE,
                answer("JT: Paging ignore list (0 nodes)...", "P1: JT JT Ignores:\nList empty.\n"),
            )
        assertTrue(list.entries.isEmpty() && list.started && list.complete)
    }

    @Test
    fun `commands carry the full node id`() {
        assertEquals("FAV !0a1b2c3d", nodeListCommand(NexusNodeListKind.FAVOURITES, add = true, num = 0x0a1b2c3d))
        assertEquals("UNIGNORE !00000002", nodeListCommand(NexusNodeListKind.IGNORED, add = false, num = 2))
        assertEquals("NIGN ADD !ffffff01", nodeListCommand(NexusNodeListKind.NEXUS_IGNORE, add = true, num = -255))
        assertNull(nodeListCommand(NexusNodeListKind.IGNORED, add = true, num = 0))
        assertNull(nodeListCommand(NexusNodeListKind.IGNORED, add = true, num = -1))
        assertEquals(0x0a1b2c3d, parseNodeId("!0a1b2c3d"))
        assertEquals(0x0a1b2c3d, parseNodeId(" 0A1B2C3D "))
        assertNull(parseNodeId("!0a1b"))
        assertNull(parseNodeId("AAAA"))
    }

    @Test
    fun `queries match the list commands only`() {
        assertTrue(NexusQuery.NEXUS_IGNORE.matches("nign"))
        assertTrue(!NexusQuery.NEXUS_IGNORE.matches("NIGN ADD !0a1b2c3d"))
        assertTrue(!NexusQuery.IGNORED.matches("IGNORE !0a1b2c3d"))
        assertTrue(NexusQuery.FAVOURITES.matches("FAVS"))
    }
}
