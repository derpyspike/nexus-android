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

import org.meshtastic.core.model.Node
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.model.wardrive.LocationEstimate
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSource
import org.meshtastic.core.model.wardrive.haversineMeters

/** How many likely nodes the transmitter list shows for one relay byte or path hash. */
internal const val MAX_CANDIDATES = 5

private const val RELAY_BYTE_MASK = 0xFF

/**
 * The nodes a transmitter could be, most likely first, as display labels.
 *
 * A zero-hop sender is one known node. A relay byte matches every node whose number ends in it, ranked by: heard
 * directly in this session under that number, then closest to the session's location estimate for that byte, then
 * fewest hops away, then most recently heard. A JenCore hash matches the contacts whose public key starts with it, most
 * recently heard first. Nothing here is certain; the list only narrows the guess.
 */
internal fun candidatesFor(
    source: WardriveSource,
    packets: List<WardrivePacket>,
    nodes: Map<Int, Node>,
    estimate: LocationEstimate?,
    contacts: List<RawTunnelContact>,
): List<String> = when (source) {
    is WardriveSource.Node -> listOfNotNull(nodes[source.num]?.label())
    is WardriveSource.Relay -> relayCandidates(source.byte, packets, nodes, estimate).map { it.label() }
    is WardriveSource.JenCoreRelay -> contactCandidates(source.hash, contacts)
    is WardriveSource.JenCoreSender -> contactCandidates(source.hash, contacts)
}

internal fun relayCandidates(
    byte: Int,
    packets: List<WardrivePacket>,
    nodes: Map<Int, Node>,
    estimate: LocationEstimate?,
): List<Node> {
    val heardDirect = packets.filter { it.isDirect == true }.groupingBy { it.fromNum }.eachCount()
    fun distance(node: Node): Double? = estimate
        ?.takeIf { node.validPosition != null }
        ?.let { target ->
            haversineMeters(target.latitude, target.longitude, node.latitude, node.longitude)
        }
    return nodes.values
        .filter { (it.num and RELAY_BYTE_MASK) == (byte and RELAY_BYTE_MASK) }
        .sortedWith(
            compareByDescending<Node> { heardDirect[it.num] ?: 0 }
                .thenBy { distance(it) ?: Double.MAX_VALUE }
                .thenBy { if (it.hopsAway < 0) Int.MAX_VALUE else it.hopsAway }
                .thenByDescending { it.lastHeard },
        )
        .take(MAX_CANDIDATES)
}

private fun contactCandidates(hash: String, contacts: List<RawTunnelContact>): List<String> = contacts
    .filter { it.publicKey.hex().startsWith(hash, ignoreCase = true) }
    .sortedByDescending { it.lastHeard }
    .take(MAX_CANDIDATES)
    .map { it.name }

private fun Node.label(): String {
    val short = user.short_name.takeIf { it.isNotBlank() }
    return if (short == null) effectiveLongName else "$effectiveLongName ($short)"
}
