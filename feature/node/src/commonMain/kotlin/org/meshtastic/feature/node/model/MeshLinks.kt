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

import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.fullRouteDiscovery
import org.meshtastic.core.model.inboundRouteDiscovery
import org.meshtastic.core.model.neighborInfo
import org.meshtastic.proto.PortNum
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Links between nodes as the app has already seen them: in traceroutes that reached or passed this phone and in
 * neighbour reports. Nothing here asks the mesh for anything.
 */

/** Where a link reading came from. */
enum class LinkSource {
    TRACEROUTE,
    NEIGHBOR_INFO,
}

/** One sighting of [to] hearing [from]. [snr] is in dB as [to] measured it, or null when it was not reported. */
data class LinkReading(val from: Int, val to: Int, val snr: Float?, val time: Long, val source: LinkSource)

private const val SNR_UNKNOWN = -128
private const val QUARTER_DB = 4f

private fun Int.isRealNode(): Boolean = this != 0 && this != NodeAddress.NODENUM_BROADCAST

/**
 * The hops of one traced path. [nodes] is the path in travel order and [quarterDb] the SNR each receiver wrote, in
 * quarter dB. The readings carry SNR only when there is exactly one figure per hop: with any other count there is no
 * telling which hop a figure belongs to, so none is assigned. A hop next to a relay that did not name itself is left
 * out, because the two nodes around the gap are not known to hear each other.
 */
fun routeLinkReadings(nodes: List<Int>, quarterDb: List<Int>, time: Long): List<LinkReading> {
    val hops = nodes.size - 1
    if (hops < 1) return emptyList()
    val aligned = quarterDb.size == hops
    return (0 until hops).mapNotNull { index ->
        val from = nodes[index]
        val to = nodes[index + 1]
        val snr = quarterDb.getOrNull(index)?.takeIf { aligned && it != SNR_UNKNOWN }?.let { it / QUARTER_DB }
        LinkReading(from, to, snr, time, LinkSource.TRACEROUTE).takeIf {
            from.isRealNode() && to.isRealNode() && from != to
        }
    }
}

/**
 * The link readings in one stored packet.
 * - A traceroute reply: its forward path, and its return path only when the reply was addressed to this node. A reply
 *   overheard on its way still has an unfinished return path.
 * - A traceroute request addressed to this node: the path it took to get here. Requests overheard in passing are
 *   unfinished and are not used.
 * - A neighbour report: each neighbour as heard by the reporting node.
 */
fun MeshLog.linkReadings(ourNodeNum: Int?): List<LinkReading> {
    val packet = fromRadio.packet ?: return emptyList()
    val forUs = ourNodeNum != null && packet.to == ourNodeNum
    return when (packet.decoded?.portnum) {
        PortNum.NEIGHBORINFO_APP -> {
            val report = packet.neighborInfo
            val reporter = report?.node_id?.takeIf { it != 0 } ?: packet.from
            report?.neighbors.orEmpty().mapNotNull { neighbor ->
                LinkReading(
                    from = neighbor.node_id,
                    to = reporter,
                    snr = neighbor.snr.takeIf { it.isFinite() && it != 0f },
                    time = received_date,
                    source = LinkSource.NEIGHBOR_INFO,
                )
                    .takeIf { it.from.isRealNode() && it.to.isRealNode() && it.from != it.to }
            }
        }

        PortNum.TRACEROUTE_APP ->
            if (packet.decoded?.want_response == true) {
                packet.inboundRouteDiscovery
                    ?.takeIf { forUs }
                    ?.let { routeLinkReadings(it.route, it.snr_towards, received_date) }
                    .orEmpty()
            } else {
                packet.fullRouteDiscovery
                    ?.let { route ->
                        val back =
                            if (forUs) {
                                routeLinkReadings(route.route_back, route.snr_back, received_date)
                            } else {
                                emptyList()
                            }
                        routeLinkReadings(route.route, route.snr_towards, received_date) + back
                    }
                    .orEmpty()
            }

        else -> emptyList()
    }
}

/** What is known about one direction of a link. */
data class LinkDirection(val count: Int, val lastSnr: Float?, val averageSnr: Float?, val lastTime: Long)

/** Two nodes seen to hear each other, with [a] the lower node number. A null direction was never seen. */
data class MeshLink(
    val a: Int,
    val b: Int,
    val aToB: LinkDirection?,
    val bToA: LinkDirection?,
    val sources: Set<LinkSource>,
) {
    val lastTime: Long
        get() = maxOf(aToB?.lastTime ?: 0, bToA?.lastTime ?: 0)

    val count: Int
        get() = (aToB?.count ?: 0) + (bToA?.count ?: 0)

    /** The weaker of the two directions' average SNR, or the only one known. */
    val weakestSnr: Float?
        get() = listOfNotNull(aToB?.averageSnr, bToA?.averageSnr).minOrNull()
}

private fun List<LinkReading>.direction(): LinkDirection? {
    if (isEmpty()) return null
    val newest = maxBy { it.time }
    val measured = mapNotNull { it.snr }
    return LinkDirection(
        count = size,
        // The newest reading that has a figure, so one reply without SNR does not blank the link.
        lastSnr = filter { it.snr != null }.maxByOrNull { it.time }?.snr,
        averageSnr = measured.takeIf { it.isNotEmpty() }?.average()?.toFloat(),
        lastTime = newest.time,
    )
}

/** Every pair of nodes with at least one reading, most recently seen first. */
fun buildMeshLinks(readings: List<LinkReading>): List<MeshLink> = readings
    .groupBy { minOf(it.from, it.to) to maxOf(it.from, it.to) }
    .map { (pair, all) ->
        val (a, b) = pair
        MeshLink(
            a = a,
            b = b,
            aToB = all.filter { it.from == a }.direction(),
            bToA = all.filter { it.from == b }.direction(),
            sources = all.map { it.source }.toSet(),
        )
    }
    .sortedByDescending { it.lastTime }

/** A link as one of its two nodes sees it. */
data class NodeLink(
    val other: Int,
    /** How this node heard the other one. */
    val heardHere: LinkDirection?,
    /** How the other node heard this one. */
    val heardThere: LinkDirection?,
    val lastTime: Long,
    val sources: Set<LinkSource>,
)

/** The links one end of which is [nodeNum], most recently seen first. */
fun List<MeshLink>.through(nodeNum: Int): List<NodeLink> = mapNotNull { link ->
    when (nodeNum) {
        link.a -> NodeLink(link.b, heardHere = link.bToA, heardThere = link.aToB, link.lastTime, link.sources)
        link.b -> NodeLink(link.a, heardHere = link.aToB, heardThere = link.bToA, link.lastTime, link.sources)
        else -> null
    }
}

/** A node's place in the drawing, each coordinate from 0 to 1. */
data class GraphPoint(val x: Float, val y: Float)

private const val CENTRE = 0.5f
private const val MAX_RADIUS = 0.46f
private const val FULL_TURN = (2 * PI).toFloat()

/**
 * Places the nodes of [links] on rings around [centre]: ring 1 holds the nodes linked to it, ring 2 theirs, and so on.
 * Nodes that no chain of links connects to the centre go on one more ring outside. Within a ring the nodes follow the
 * order of the nodes that led to them, which keeps most lines from crossing. Without a usable centre the node with the
 * most links takes its place. The result depends only on the input, so the picture does not jump between redraws.
 */
fun layoutMeshGraph(links: List<MeshLink>, centre: Int?): Map<Int, GraphPoint> {
    val neighbours = mutableMapOf<Int, MutableSet<Int>>()
    links.forEach { link ->
        neighbours.getOrPut(link.a) { mutableSetOf() }.add(link.b)
        neighbours.getOrPut(link.b) { mutableSetOf() }.add(link.a)
    }
    if (neighbours.isEmpty()) return emptyMap()
    val root = centre?.takeIf { it in neighbours } ?: neighbours.entries.sortedBy { it.key }.maxBy { it.value.size }.key
    val rings = mutableListOf(listOf(root))
    val placed = mutableSetOf(root)
    while (true) {
        val next = rings.last().flatMap { neighbours[it].orEmpty().sorted() }.filter { placed.add(it) }
        if (next.isEmpty()) break
        rings += next
    }
    val loose = neighbours.keys.filterNot { it in placed }.sorted()
    if (loose.isNotEmpty()) rings += loose
    val outer = (rings.size - 1).coerceAtLeast(1)
    val points = mutableMapOf(root to GraphPoint(CENTRE, CENTRE))
    rings.drop(1).forEachIndexed { index, ring ->
        val radius = MAX_RADIUS * (index + 1) / outer
        ring.forEachIndexed { slot, node ->
            // Half a slot of offset per ring keeps a node from sitting exactly behind its parent's label.
            val angle = FULL_TURN * (slot + index * CENTRE) / ring.size
            points[node] = GraphPoint(CENTRE + radius * cos(angle), CENTRE + radius * sin(angle))
        }
    }
    return points
}
