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
package org.meshtastic.feature.node.jencore.trace

import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.MeshCoreTraceEcho
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class TraceRunTest {
    private val hashes = listOf("aa".decodeHex(), "bb".decodeHex(), "aa".decodeHex())
    private val run = TraceRun(title = "Hill", tag = 7, hashes = hashes, sentAt = 1_000)

    private fun echo(vararg snrs: Float, tag: Long = 7) = MeshCoreTraceEcho(tag, 1, hashes, snrs.toList())

    @Test
    fun `copies fill in the SNRs until the last one ends the run`() {
        val partial = run.heard(echo(10f), rssi = -100, snr = 1f, at = 2_000)
        val older = partial.heard(echo(), rssi = -100, snr = 1f, at = 2_100)
        val done = older.heard(echo(10f, -2f, 6.5f), rssi = -95, snr = 4.25f, at = 4_500)

        assertEquals(TraceState.WAITING, partial.state)
        assertEquals(listOf(10f), older.snrs)
        assertEquals(TraceState.DONE, done.state)
        assertEquals(listOf(10f, -2f, 6.5f), done.snrs)
        assertEquals(-95, done.finalRssi)
        assertEquals(3_500L, done.roundTripMillis)
        assertEquals(3, done.copiesHeard)
    }

    @Test
    fun `other traces and late copies change nothing`() {
        assertSame(run, run.heard(echo(1f, tag = 8), rssi = null, snr = null, at = 2_000))
        val timedOut = run.heard(echo(3f), rssi = null, snr = null, at = 2_000).timedOut()
        assertEquals(TraceState.NO_ANSWER, timedOut.state)
        assertEquals(listOf(3f), timedOut.snrs)
        assertSame(timedOut, timedOut.heard(echo(3f, 1f, 2f), rssi = null, snr = null, at = 9_000))
        assertNull(timedOut.roundTripMillis)
    }
}
