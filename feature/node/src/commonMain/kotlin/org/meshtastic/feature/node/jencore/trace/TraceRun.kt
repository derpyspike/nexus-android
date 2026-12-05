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

import okio.ByteString
import org.meshtastic.core.model.MeshCoreTraceEcho

/** Where a trace stands. */
enum class TraceState {
    /** Sent; copies may still be coming back. */
    WAITING,

    /** The last hop's copy came home, so every SNR is in. */
    DONE,

    /** Time ran out before the last copy; whatever SNRs arrived stay shown. */
    NO_ANSWER,

    /** The radio did not take the frame. */
    NOT_SENT,
}

/**
 * One trace the app sent along [hashes] and what came back. [snrs] holds, for each hop, the SNR that hop heard the
 * frame with, filled in as copies are overheard. [finalRssi] and [finalSnr] are how our radio heard the last copy.
 */
data class TraceRun(
    val title: String,
    val tag: Long,
    val hashes: List<ByteString>,
    val sentAt: Long,
    val state: TraceState = TraceState.WAITING,
    val snrs: List<Float> = emptyList(),
    val copiesHeard: Int = 0,
    val finalRssi: Int? = null,
    val finalSnr: Float? = null,
    val doneAt: Long? = null,
) {
    /** Milliseconds from sending to the last copy, or null until it came. */
    val roundTripMillis: Long?
        get() = doneAt?.let { it - sentAt }

    /**
     * Takes in a copy heard on the air. Copies of other traces, and anything after the run ended, change nothing. A
     * copy with more SNRs than seen so far extends the list; the complete one ends the run.
     */
    fun heard(echo: MeshCoreTraceEcho, rssi: Int?, snr: Float?, at: Long): TraceRun {
        if (echo.tag != tag || state != TraceState.WAITING || echo.hashes != hashes) return this
        val longer = if (echo.snrs.size > snrs.size) echo.snrs else snrs
        val counted = copy(snrs = longer, copiesHeard = copiesHeard + 1)
        return if (echo.complete) {
            counted.copy(state = TraceState.DONE, finalRssi = rssi, finalSnr = snr, doneAt = at)
        } else {
            counted
        }
    }

    /** Ends a run still waiting; a finished one keeps its result. */
    fun timedOut(): TraceRun = if (state == TraceState.WAITING) copy(state = TraceState.NO_ANSWER) else this
}
