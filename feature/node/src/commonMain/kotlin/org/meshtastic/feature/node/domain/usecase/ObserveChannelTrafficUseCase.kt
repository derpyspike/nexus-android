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
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Single
import org.meshtastic.core.common.util.nowSeconds
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.packetCountToday
import org.meshtastic.core.model.util.getChannel
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.RadioConfigRepository

data class NodeChannelTraffic(val node: Node, val count: Int)

data class ChannelTrafficStat(
    val channel: Int,
    val encrypted: Boolean,
    val channelName: String?,
    val total: Int,
    val nodes: List<NodeChannelTraffic>,
)

data class NodeTrafficStats(
    val total: Long,
    val today: Int,
    val ports: Map<Int, Int>,
    val channels: List<ChannelTrafficStat>,
)

/** Aggregates packet counts per channel/hash and per node, newest counts first. */
@Single
class ObserveChannelTrafficUseCase(
    private val meshLogRepository: MeshLogRepository,
    private val nodeRepository: NodeRepository,
    private val radioConfigRepository: RadioConfigRepository,
) {
    operator fun invoke(): Flow<List<ChannelTrafficStat>> = combine(
        meshLogRepository.getChannelTraffic(),
        nodeRepository.nodeDBbyNum,
        radioConfigRepository.channelSetFlow,
    ) { rows, nodes, channelSet ->
        rows
            .groupBy { it.channel to it.encrypted }
            .map { (key, entries) ->
                ChannelTrafficStat(
                    channel = key.first,
                    encrypted = key.second,
                    channelName = if (key.second) null else channelSet.getChannel(key.first)?.name,
                    total = entries.sumOf { it.count },
                    nodes =
                    entries
                        .mapNotNull { entry ->
                            nodes[entry.nodeNum]?.let { NodeChannelTraffic(it, entry.count) }
                        }
                        .sortedByDescending { it.count },
                )
            }
            .sortedByDescending { it.total }
    }

    /** Total, today's count, per-port and per-channel stats for one node. */
    fun forNode(nodeNum: Int): Flow<NodeTrafficStats> = combine(
        meshLogRepository.getPortTraffic(nodeNum),
        invoke(),
        nodeRepository.nodeDBbyNum,
    ) { ports, channels, nodes ->
        val node = nodes[nodeNum]
        val now = nowSeconds.toInt()
        NodeTrafficStats(
            total = node?.packetCount ?: 0,
            today = node?.packetCountToday(now) ?: 0,
            ports = ports.associate { it.portNum to it.count },
            channels =
            channels.mapNotNull { stat ->
                stat.nodes
                    .firstOrNull { it.node.num == nodeNum }
                    ?.let {
                        stat.copy(total = it.count, nodes = listOf(it))
                    }
            },
        )
    }
        .map { it }
}
