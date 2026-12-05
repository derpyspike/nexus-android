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
package org.meshtastic.feature.node.wardrive

import org.meshtastic.core.model.wardrive.EstimateQuality
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WardriveSessionViewTest {
    private fun packet(
        lat: Double?,
        lon: Double?,
        rssi: Int? = -90,
        relay: Int? = 0xAB,
        hops: Int? = 2,
        from: Int = 7,
        fixAge: Long? = 500,
    ) = WardrivePacket(
        sessionId = 1,
        time = 0,
        latitude = lat,
        longitude = lon,
        fixAgeMillis = fixAge,
        fromNum = from,
        relayNode = relay,
        hopsAway = hops,
        rssi = rssi,
    )

    @Test
    fun `packets are counted by fix state and nothing is dropped`() {
        val view =
            buildSessionView(
                listOf(
                    packet(40.0, -3.0),
                    packet(40.0, -3.0, fixAge = 60_000),
                    packet(null, null, fixAge = null),
                ),
            )

        assertEquals(3, view.packets.size)
        assertEquals(2, view.located)
        assertEquals(1, view.staleFix)
        assertEquals(1, view.noFix)
    }

    @Test
    fun `direct and relayed receptions are separate transmitters`() {
        val view =
            buildSessionView(
                listOf(
                    packet(40.0, -3.0, hops = 0, from = 0x1AB),
                    packet(40.001, -3.0, hops = 2, from = 0x1AB),
                    packet(40.002, -3.0, hops = 3, from = 0x999),
                ),
            )

        assertEquals(
            listOf(WardriveSource.Relay(0xAB) to 2, WardriveSource.Node(0x1AB) to 1),
            view.sources.map { it.source to it.packets },
        )
    }

    @Test
    fun `a transmitter heard only without a fix has no estimate`() {
        val view = buildSessionView(listOf(packet(null, null), packet(null, null)))

        assertNull(view.sources.single().estimate)
        assertTrue(view.estimates.isEmpty())
    }

    @Test
    fun `rough estimates are hidden until asked for`() {
        val view = buildSessionView(listOf(packet(40.0, -3.0), packet(40.001, -3.0)))
        assertEquals(EstimateQuality.ROUGH, view.sources.single().estimate?.quality)

        assertTrue(view.visibleEstimates(WardriveFilter()).isEmpty())
        assertEquals(1, view.visibleEstimates(WardriveFilter(showRough = true)).size)
        assertTrue(view.visibleEstimates(WardriveFilter(showRough = true, showEstimates = false)).isEmpty())
    }

    @Test
    fun `the source filter narrows both receptions and estimates`() {
        val view =
            buildSessionView(
                listOf(packet(40.0, -3.0), packet(40.001, -3.0, relay = 0x10), packet(null, null, relay = 0x10)),
            )
        val filter = WardriveFilter(source = WardriveSource.Relay(0x10), showRough = true)

        assertEquals(1, view.visiblePackets(filter).size)
        assertEquals(listOf(WardriveSource.Relay(0x10)), view.visibleEstimates(filter).map { it.source })
        assertEquals(2, view.visiblePackets(WardriveFilter()).size)
    }

    @Test
    fun `distance follows the located receptions`() {
        val view = buildSessionView(listOf(packet(40.0, -3.0), packet(null, null), packet(40.009, -3.0)))

        // 0.009 degrees of latitude is about one kilometre.
        assertTrue(view.distanceMeters in 990.0..1_010.0, "was ${view.distanceMeters}")
    }

    @Test
    fun `signal colours step from strong to weak and mark a missing reading`() {
        assertEquals(RSSI_STEPS.first().second, rssiColor(-60))
        assertEquals(RSSI_STEPS.last().second, rssiColor(-130))
        assertEquals(UNKNOWN_RSSI_COLOR, rssiColor(null))
        assertEquals("1 h 05 min", formatSessionDuration(65 * 60_000L))
        assertEquals("12 min", formatSessionDuration(12 * 60_000L + 59_000))
    }
}
