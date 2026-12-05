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
package org.meshtastic.feature.node.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.koin.core.annotation.Single
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.RelayNodeTraffic
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository

/** A node whose number ends in a relay byte. [directCount] zero-hop packets from it carried that byte. */
data class RelayCandidate(val node: Node, val directCount: Int)

/** One relay byte's traffic with its share of all radio-heard packets and the nodes it could be. */
data class RelayStat(val traffic: RelayNodeTraffic, val percent: Double, val candidates: List<RelayCandidate>)

data class RelayStats(val total: Int = 0, val relays: List<RelayStat> = emptyList())

/**
 * Packets heard over the radio, grouped by `relay_node`.
 *
 * The packet only carries the last byte of the transmitting node's number, so up to one in 256 nodes share a value. The
 * candidates are every known node ending in that byte, best evidence first: nodes we heard that byte from with no hop
 * used, then nodes known to be in direct range, then the most recently heard.
 */
@Single
class ObserveRelayTrafficUseCase(
    private val meshLogRepository: MeshLogRepository,
    private val nodeRepository: NodeRepository,
) {
    operator fun invoke(since: Long): Flow<RelayStats> = combine(
        meshLogRepository.getRelayTraffic(since),
        meshLogRepository.getRelayDirectSenders(since),
        nodeRepository.nodeDBbyNum,
        nodeRepository.ourNodeInfo,
    ) { rows, directSenders, nodes, ourNode ->
        val total = rows.sumOf { it.count }
        val directByRelay = directSenders.groupBy { it.relayNode }
        val nodesByByte = nodes.values.filter { it.num != ourNode?.num }.groupBy { it.num and RELAY_BYTE_MASK }
        RelayStats(
            total = total,
            relays =
            rows.map { row ->
                val direct = directByRelay[row.relayNode].orEmpty().associate { it.nodeNum to it.count }
                RelayStat(
                    traffic = row,
                    percent = if (total == 0) 0.0 else row.count * PERCENT / total,
                    candidates =
                    nodesByByte[row.relayNode and RELAY_BYTE_MASK]
                        .orEmpty()
                        .map { node -> RelayCandidate(node, direct[node.num] ?: 0) }
                        .sortedWith(CANDIDATE_ORDER),
                )
            },
        )
    }

    private companion object {
        const val RELAY_BYTE_MASK = 0xFF
        const val PERCENT = 100.0

        val CANDIDATE_ORDER: Comparator<RelayCandidate> =
            compareByDescending<RelayCandidate> { it.directCount }
                .thenBy { if (it.node.hopsAway < 0) Int.MAX_VALUE else it.node.hopsAway }
                .thenByDescending { it.node.lastHeard }
    }
}
