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
package org.meshtastic.feature.node.jencore.discover

import okio.ByteString
import org.meshtastic.core.model.MeshCoreDiscovered
import org.meshtastic.core.model.MeshCoreRegionScan

/** A repeater that answered our discovery request. */
data class DiscoveredRepeater(
    val publicKey: ByteString,
    /** SNR it heard our request with, in dB. */
    val snrThere: Float,
    /** How our radio heard its answer. */
    val rssiHere: Int?,
    val snrHere: Float?,
    val heardAt: Long,
)

enum class DiscoverState {
    LISTENING,
    DONE,
    NOT_SENT,
}

/** One discovery request and the repeaters that answered it so far. */
data class RepeaterDiscovery(
    val tag: Long,
    val sentAt: Long,
    val state: DiscoverState,
    val found: List<DiscoveredRepeater> = emptyList(),
) {
    /** Adds [answer] when it carries our tag and comes from a repeater not yet listed; late answers still count. */
    fun heard(answer: MeshCoreDiscovered, rssi: Int?, snr: Float?, at: Long): RepeaterDiscovery {
        val known = found.any { it.publicKey == answer.publicKey }
        val fresh = state != DiscoverState.NOT_SENT && answer.tag == tag && !known
        if (!fresh) return this
        return copy(found = found + DiscoveredRepeater(answer.publicKey, answer.snrThere, rssi, snr, at))
    }

    fun finished(): RepeaterDiscovery = if (state == DiscoverState.LISTENING) copy(state = DiscoverState.DONE) else this
}

/** A region scan: running, or finished with [result]; [typed] are the names the user asked to try. */
data class RegionScanState(
    val running: Boolean,
    val result: MeshCoreRegionScan? = null,
    val typed: List<String> = emptyList(),
)
