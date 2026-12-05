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
import org.meshtastic.core.model.wardrive.LocationEstimate
import org.meshtastic.core.model.wardrive.NamedEstimate
import org.meshtastic.core.model.wardrive.RelayLocationEstimator
import org.meshtastic.core.model.wardrive.WardriveFix
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSource
import org.meshtastic.core.model.wardrive.haversineMeters
import org.meshtastic.core.model.wardrive.source
import org.meshtastic.core.model.wardrive.toSignalSamples

/** A transmitter heard in the session, how often, and where it probably is (null with no located reception). */
data class SourceSummary(val source: WardriveSource, val packets: Int, val estimate: LocationEstimate?)

/** Everything the session screen shows, derived from the stored packets. */
data class WardriveSessionView(
    val packets: List<WardrivePacket> = emptyList(),
    val sources: List<SourceSummary> = emptyList(),
    val located: Int = 0,
    val staleFix: Int = 0,
    val noFix: Int = 0,
    val distanceMeters: Double = 0.0,
) {
    /** The `rx_sf_tier` values heard in the session, for the SF/tier filter; empty on radios that do not report it. */
    val sfTiers: List<Int>
        get() = packets.mapNotNull { packet -> packet.sfTier?.takeIf { it != 0 } }.distinct().sorted()

    val estimates: List<NamedEstimate>
        get() = sources.mapNotNull { summary -> summary.estimate?.let { NamedEstimate(summary.source, it) } }
}

/** Which receptions to show by how they reached us. */
enum class HopFilter {
    ALL,
    DIRECT,
    RELAYED,
}

/** What the map colours each reception by. */
enum class WardriveColorBy {
    RSSI,
    SNR,
    RELAY,
}

/**
 * What the user chose to look at. [source] null shows every transmitter and [kind] null every protocol. [colorBy] only
 * changes the map colours, never which receptions are shown.
 */
data class WardriveFilter(
    val source: WardriveSource? = null,
    val kind: WardriveKind? = null,
    val hops: HopFilter = HopFilter.ALL,
    val colorBy: WardriveColorBy = WardriveColorBy.RSSI,
    val showEstimates: Boolean = true,
    val showRough: Boolean = false,
    /** Raw `rx_sf_tier` to keep, or null for every SF and TIER detector. */
    val sfTier: Int? = null,
)

/**
 * True when the packet was heard from the node that sent it, false when a repeater passed it on, null when the packet
 * does not say (no hop count, or an RNode frame).
 */
internal val WardrivePacket.isDirect: Boolean?
    get() =
        when (kind) {
            WardriveKind.MESHTASTIC -> hopsAway?.let { it == 0 }
            WardriveKind.JENCORE -> if (jcRoute == null) null else jcPath.isNullOrEmpty()
            WardriveKind.RNODE -> null
        }

/** The protocol a transmitter belongs to. */
internal val WardriveSource.kind: WardriveKind
    get() =
        when (this) {
            is WardriveSource.Node,
            is WardriveSource.Relay,
            -> WardriveKind.MESHTASTIC

            is WardriveSource.JenCoreSender,
            is WardriveSource.JenCoreRelay,
            -> WardriveKind.JENCORE
        }

/** True when the transmitter is heard directly: a zero-hop sender, as opposed to a relay byte or path hash. */
internal val WardriveSource.isDirect: Boolean
    get() = this is WardriveSource.Node || this is WardriveSource.JenCoreSender

private fun HopFilter.accepts(direct: Boolean?): Boolean = when (this) {
    HopFilter.ALL -> true
    HopFilter.DIRECT -> direct == true
    HopFilter.RELAYED -> direct == false
}

/** True when [packet] passes every part of the filter except the fix check. */
internal fun WardriveFilter.matches(packet: WardrivePacket): Boolean = (kind == null || packet.kind == kind) &&
    hops.accepts(packet.isDirect) &&
    (source == null || packet.source == source) &&
    (sfTier == null || packet.sfTier == sfTier)

/** True when [candidate] can appear under the chosen protocol and hop filters, for the transmitter list. */
internal fun WardriveFilter.allows(candidate: WardriveSource): Boolean =
    (kind == null || candidate.kind == kind) && hops.accepts(candidate.isDirect)

internal fun buildSessionView(packets: List<WardrivePacket>): WardriveSessionView {
    val sources =
        packets
            .groupBy { it.source }
            .mapNotNull { (source, group) ->
                source?.let { SourceSummary(it, group.size, RelayLocationEstimator.estimate(group.toSignalSamples())) }
            }
            .sortedByDescending { it.packets }
    return WardriveSessionView(
        packets = packets,
        sources = sources,
        located = packets.count { it.hasFix },
        staleFix = packets.count { it.fixState == WardriveFix.STALE },
        noFix = packets.count { it.fixState == WardriveFix.NONE },
        distanceMeters = trackLength(packets),
    )
}

/** Receptions [filter] selects, located or not: what the graphs plot. */
internal fun WardriveSessionView.filteredPackets(filter: WardriveFilter): List<WardrivePacket> = packets.filter {
    filter.matches(it)
}

/** Receptions to draw for [filter]: located ones only. */
internal fun WardriveSessionView.visiblePackets(filter: WardriveFilter): List<WardrivePacket> = packets.filter {
    it.hasFix && filter.matches(it)
}

/**
 * Estimates to draw for [filter]. Rough ones are only shown when asked for, so a guess is never mistaken for a located
 * transmitter by default.
 */
internal fun WardriveSessionView.visibleEstimates(filter: WardriveFilter): List<NamedEstimate> =
    if (!filter.showEstimates) {
        emptyList()
    } else {
        estimates.filter { named ->
            (filter.source == null || named.source == filter.source) &&
                filter.allows(named.source) &&
                (filter.showRough || named.estimate.quality == EstimateQuality.GOOD)
        }
    }

/** Distance along the logged fixes. A jump between two receptions counts as a straight line. */
private fun trackLength(packets: List<WardrivePacket>): Double {
    val fixes = packets.mapNotNull { packet -> packet.latitude?.let { lat -> packet.longitude?.let { lat to it } } }
    return fixes.zipWithNext { a, b -> haversineMeters(a.first, a.second, b.first, b.second) }.sum()
}
