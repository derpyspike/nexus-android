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
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository

data class NodePortTraffic(val node: Node, val count: Int)

data class PortTrafficStat(val portNum: Int, val total: Int, val nodes: List<NodePortTraffic>)

/** Aggregates decrypted packet counts per port and per node, busiest port first. */
@Single
class ObservePortTrafficUseCase(
    private val meshLogRepository: MeshLogRepository,
    private val nodeRepository: NodeRepository,
) {
    operator fun invoke(): Flow<List<PortTrafficStat>> =
        combine(meshLogRepository.getPortTraffic(), nodeRepository.nodeDBbyNum) { rows, nodes ->
            rows
                .groupBy { it.portNum }
                .map { (portNum, entries) ->
                    PortTrafficStat(
                        portNum = portNum,
                        total = entries.sumOf { it.count },
                        nodes =
                        entries
                            .mapNotNull { entry ->
                                nodes[entry.nodeNum]?.let { node -> NodePortTraffic(node, entry.count) }
                            }
                            .sortedByDescending { it.count },
                    )
                }
                .sortedByDescending { it.total }
        }
}
