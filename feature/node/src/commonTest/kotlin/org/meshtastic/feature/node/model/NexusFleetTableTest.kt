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

class NexusFleetTableTest {
    private val rows =
        listOf(
            NexusFleetRow(1, "Alpha", version = "2.8.301", heapPercent = 90, processed = 100, dropped = 2),
            NexusFleetRow(
                2,
                "Bravo \"base\", roof",
                version = "2.8.290",
                standing = NexusVersionStanding.OLDER,
                heapPercent = 40,
            ),
            NexusFleetRow(3, "Charlie", uptimeSeconds = 7_200),
        )

    @Test
    fun `sorting puts unknown values last in both directions`() {
        assertEquals(listOf(1, 2, 3), sortFleet(rows, NexusFleetColumn.HEAP, descending = true).map { it.nodeNum })
        assertEquals(listOf(2, 1, 3), sortFleet(rows, NexusFleetColumn.HEAP, descending = false).map { it.nodeNum })
        assertEquals(listOf(1, 2, 3), sortFleet(rows, NexusFleetColumn.NODE, descending = false).map { it.nodeNum })
    }

    @Test
    fun `levels mark a full heap many drops and older firmware`() {
        assertEquals(NexusFleetLevel.BAD, heapLevel(90))
        assertEquals(NexusFleetLevel.WATCH, heapLevel(75))
        assertEquals(NexusFleetLevel.OK, heapLevel(null))
        assertEquals(NexusFleetLevel.WATCH, dropsLevel(0.06f))
        assertEquals(NexusFleetLevel.BAD, dropsLevel(0.2f))
        assertEquals(NexusFleetLevel.BAD, versionLevel(NexusVersionStanding.OLDER))
    }

    @Test
    fun `the CSV quotes awkward names and leaves unknown cells empty`() {
        val lines = fleetCsv(rows).lines()

        assertEquals("node_num,name,version,uptime_s,heap_pct,processed,dropped,last_answer_ms", lines[0])
        assertEquals("1,Alpha,2.8.301,,90,100,2,0", lines[1])
        assertEquals("2,\"Bravo \"\"base\"\", roof\",2.8.290,,40,,,0", lines[2])
        assertEquals("3,Charlie,,7200,,,,0", lines[3])
    }
}
