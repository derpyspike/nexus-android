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

import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.NodeAddress

/** Every traceroute across all nodes, split the way the Traceroutes screen shows them. Both lists are newest first. */
internal data class TracerouteHistory(
    /** Traces this radio ran: requests this app sent with their answers, plus answers to traces started elsewhere. */
    val ours: List<TraceroutePoint> = emptyList(),
    /** Traces other nodes ran to this radio. */
    val tracedBy: List<TraceroutePoint> = emptyList(),
)

/**
 * Builds [TracerouteHistory] from this app's outgoing traceroute requests and every traceroute log other nodes sent.
 *
 * Broadcast (zero-hop) requests and their replies are left out: the zero-hop tab groups them per broadcast.
 * [zeroHopReplyUuids] names those replies, which otherwise look like answers to a trace started elsewhere.
 */
internal fun buildTracerouteHistory(
    outgoingRequests: List<MeshLog>,
    remoteLogs: List<MeshLog>,
    ourNodeNum: Int?,
    zeroHopReplyUuids: Set<String> = emptySet(),
): TracerouteHistory {
    val requests = outgoingRequests.filter { it.fromRadio.packet?.to != NodeAddress.NODENUM_BROADCAST }
    val responses = remoteLogs.filter { it.fromRadio.packet?.decoded?.want_response != true }
    val observed = observedTracerouteResponses(requests, responses, excludedLogUuids = zeroHopReplyUuids)
    val ours =
        resolveTraceroutePoints(requests = requests, results = responses, observed = observed).filter {
            it.kind != TracerouteKind.TRACED_BY
        }
    val tracedBy =
        resolveTraceroutePoints(
            requests = emptyList(),
            results = emptyList(),
            tracedBy = tracedByTracerouteRequests(remoteLogs, ourNodeNum),
        )
    return TracerouteHistory(ours = ours, tracedBy = tracedBy)
}

/** The other end of this trace: the node we traced, or the node that traced us. */
internal val TraceroutePoint.otherNodeNum: Int?
    get() =
        when (kind) {
            TracerouteKind.REQUESTED -> request?.fromRadio?.packet?.to

            TracerouteKind.OBSERVED,
            TracerouteKind.TRACED_BY,
            -> result?.fromRadio?.packet?.from
        }
