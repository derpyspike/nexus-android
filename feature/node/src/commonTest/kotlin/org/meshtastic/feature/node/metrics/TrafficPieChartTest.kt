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
package org.meshtastic.feature.node.metrics

import kotlin.test.Test
import kotlin.test.assertEquals

class TrafficPieChartTest {

    @Test
    fun `keeps every slice when within the limit`() {
        val slices = listOf(TrafficSlice("a", 5), TrafficSlice("b", 3), TrafficSlice("c", 1))

        val result = groupForPie(slices, maxSlices = 6, otherLabel = "Other")

        assertEquals(slices, result)
    }

    @Test
    fun `folds the smallest slices into other`() {
        val slices = listOf(TrafficSlice("a", 10), TrafficSlice("b", 5), TrafficSlice("c", 3), TrafficSlice("d", 2))

        val result = groupForPie(slices, maxSlices = 3, otherLabel = "Other")

        assertEquals(
            listOf(TrafficSlice("a", 10), TrafficSlice("b", 5), TrafficSlice("Other", 5)),
            result,
        )
    }

    @Test
    fun `drops empty slices and sorts by size`() {
        val slices = listOf(TrafficSlice("a", 0), TrafficSlice("b", 2), TrafficSlice("c", 9))

        val result = groupForPie(slices, maxSlices = 6, otherLabel = "Other")

        assertEquals(listOf(TrafficSlice("c", 9), TrafficSlice("b", 2)), result)
    }
}
