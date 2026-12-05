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
package org.meshtastic.core.model

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdsbTrackerTest {
    private val ident = "8D4840D6202CC371C32CE0576098"
    private val even = "8D40621D58C382D690C8AC2863A7"
    private val odd = "8D40621D58C386435CC412692AD6"

    /** A batch of [frames], each as (ms offset, hex frame), at RSSI -70. */
    private fun batch(vararg frames: Pair<Int, String>): ByteString = frames
        .joinToString("") { (offset, frame) ->
            val lo = (offset and 0xFF).toString(16).padStart(2, '0')
            val hi = (offset shr 8).toString(16).padStart(2, '0')
            lo + hi + "BA" + frame
        }
        .decodeHex()

    private fun near(expected: Double, actual: Double?) =
        assertTrue(actual != null && abs(expected - actual) < 1e-4, "expected $expected, got $actual")

    @Test
    fun `an even and odd pair locates the aircraft without a receiver position`() {
        val tracker = AdsbTracker()

        tracker.receive(batch(0 to odd, 500 to even), receivedAt = 10_000, receiver = null)

        val plane = tracker.aircraft(now = 10_000).single()
        assertEquals("40621D", plane.icaoHex)
        assertEquals(AdsbFix.PAIR, plane.fix)
        near(52.2572021484375, plane.position?.latitude)
        near(3.91937255859375, plane.position?.longitude)
        assertEquals(38_000, plane.altitudeFeet)
        assertEquals(2, plane.frames)
        assertEquals(-70, plane.rssi)
        assertEquals(10_000L, plane.lastSeen)
        assertEquals(1, plane.track.size)
    }

    @Test
    fun `frames are dated back from the batch arrival by their offsets`() {
        val tracker = AdsbTracker()

        tracker.receive(batch(0 to odd, 800 to ident), receivedAt = 10_000, receiver = null)

        assertEquals(9_200L, tracker.aircraft(now = 10_000).single { it.icaoHex == "40621D" }.lastSeen)
    }

    @Test
    fun `one frame is not placed without a pair or a receiver`() {
        val tracker = AdsbTracker()

        tracker.receive(batch(0 to even), receivedAt = 1_000, receiver = null)

        assertNull(tracker.aircraft(now = 1_000).single().position)
    }

    @Test
    fun `one frame is placed near the receiver and marked so`() {
        val tracker = AdsbTracker()

        tracker.receive(batch(0 to even), receivedAt = 1_000, receiver = AdsbPosition(52.0, 4.0))

        val plane = tracker.aircraft(now = 1_000).single()
        assertEquals(AdsbFix.RECEIVER, plane.fix)
        near(52.2572021484375, plane.position?.latitude)
    }

    @Test
    fun `halves more than ten seconds apart do not make a pair`() {
        val tracker = AdsbTracker()

        tracker.receive(batch(0 to odd), receivedAt = 1_000, receiver = null)
        tracker.receive(batch(0 to even), receivedAt = 12_000, receiver = null)

        assertNull(tracker.aircraft(now = 12_000).single().position)
    }

    @Test
    fun `the call sign is kept and bad frames are counted not listed`() {
        val tracker = AdsbTracker()
        val broken = "8D4840D6202CC371C32CE0576099"

        tracker.receive(batch(0 to ident, 10 to broken), receivedAt = 1_000, receiver = null)

        assertEquals("KLM1023", tracker.aircraft(now = 1_000).single().label)
        assertEquals(AdsbStats(batches = 1, frames = 1, rejected = 1, lastBatchAt = 1_000), tracker.stats)
    }

    @Test
    fun `old aircraft drop out of the list and are pruned`() {
        val tracker = AdsbTracker()
        tracker.receive(batch(0 to ident), receivedAt = 1_000, receiver = null)

        assertEquals(emptyList(), tracker.aircraft(now = 62_000, maxAgeMillis = 60_000))
        tracker.prune(now = 1_000 + AdsbTracker.KEEP_MILLIS + 1)
        assertEquals(emptyList(), tracker.aircraft(now = 1_000))
    }
}
