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
package org.meshtastic.core.model.wardrive

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelayLocationEstimatorTest {
    private val lat0 = 40.4
    private val lon0 = -3.7
    private val metersPerLat = 6_371_000.0 * PI / 180.0
    private val metersPerLon = metersPerLat * cos(lat0 * PI / 180.0)

    private fun latOf(y: Double) = lat0 + y / metersPerLat

    private fun lonOf(x: Double) = lon0 + x / metersPerLon

    /** RSSI a transmitter at ([tx], [ty]) would give at ([x], [y]) with exponent 2.7, rounded like a real radio. */
    private fun sample(x: Double, y: Double, tx: Double, ty: Double): SignalSample {
        val distance = sqrt((x - tx) * (x - tx) + (y - ty) * (y - ty) + 100.0)
        return SignalSample(latOf(y), lonOf(x), (-30.0 - 27.0 * log10(distance)).roundToInt())
    }

    private fun distanceMeters(estimate: LocationEstimate, tx: Double, ty: Double): Double {
        val dx = (estimate.longitude - lon0) * metersPerLon - tx
        val dy = (estimate.latitude - lat0) * metersPerLat - ty
        return sqrt(dx * dx + dy * dy)
    }

    @Test
    fun `no samples give no estimate`() {
        assertNull(RelayLocationEstimator.estimate(emptyList()))
    }

    @Test
    fun `a drive around the transmitter locates it`() {
        val tx = 300.0
        val ty = 400.0
        val samples = buildList {
            for (ix in 0..10) for (iy in 0..10) add(sample(ix * 100.0, iy * 100.0, tx, ty))
        }

        val estimate = assertNotNull(RelayLocationEstimator.estimate(samples))

        assertTrue(distanceMeters(estimate, tx, ty) < 100.0, "off by ${distanceMeters(estimate, tx, ty)} m")
        assertEquals(EstimateQuality.GOOD, estimate.quality)
        assertEquals(121, estimate.positions)
    }

    @Test
    fun `a transmitter outside the driven area is still found in the right direction`() {
        val tx = 2_500.0
        val ty = 500.0
        val samples = buildList {
            for (ix in 0..10) for (iy in 0..10) add(sample(ix * 100.0, iy * 100.0, tx, ty))
        }

        val estimate = assertNotNull(RelayLocationEstimator.estimate(samples))

        // Whole-dBm readings from one side cannot pin the range, only the direction: the estimate has to land well
        // east of the driven square (x 0..1000 m), not on top of the transmitter.
        val east = (estimate.longitude - lon0) * metersPerLon
        assertTrue(east > 1_500.0, "estimate is only $east m east")
        assertTrue(distanceMeters(estimate, tx, ty) < 1_500.0, "off by ${distanceMeters(estimate, tx, ty)} m")
    }

    @Test
    fun `a straight road only gives a rough estimate`() {
        val samples = (0..30).map { sample(it * 100.0, 0.0, tx = 1_500.0, ty = 600.0) }

        val estimate = assertNotNull(RelayLocationEstimator.estimate(samples))

        assertEquals(EstimateQuality.ROUGH, estimate.quality)
    }

    @Test
    fun `two positions fall back to the stronger side and say it is rough`() {
        val weak = SignalSample(latOf(0.0), lonOf(0.0), -110)
        val strong = SignalSample(latOf(0.0), lonOf(1_000.0), -70)

        val estimate = assertNotNull(RelayLocationEstimator.estimate(listOf(weak, strong)))

        assertEquals(EstimateQuality.ROUGH, estimate.quality)
        assertEquals(2, estimate.positions)
        assertTrue(distanceMeters(estimate, 1_000.0, 0.0) < 50.0)
        assertTrue(estimate.radiusMeters >= 500.0)
        assertNull(estimate.pathLossExponent)
    }

    @Test
    fun `readings from one parked spot count as one position`() {
        val samples = List(50) { SignalSample(lat0, lon0, -80 - it % 3) }

        val estimate = assertNotNull(RelayLocationEstimator.estimate(samples))

        assertEquals(1, estimate.positions)
        assertEquals(50, estimate.samples)
        assertEquals(EstimateQuality.ROUGH, estimate.quality)
    }
}
