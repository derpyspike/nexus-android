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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Single
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.feature.node.model.MeshLink
import org.meshtastic.feature.node.model.buildMeshLinks
import org.meshtastic.feature.node.model.linkReadings
import org.meshtastic.proto.PortNum

/**
 * The links between nodes that stored traceroutes and neighbour reports show. It only reads the packet log: it never
 * asks the mesh for a traceroute or a neighbour report, and what it knows goes away as the log is pruned.
 */
@Single
class ObserveMeshLinksUseCase(
    private val meshLogRepository: MeshLogRepository,
    private val nodeRepository: NodeRepository,
    private val dispatchers: CoroutineDispatchers,
) {
    operator fun invoke(): Flow<List<MeshLink>> = combine(
        meshLogRepository.getLogsByPort(PortNum.TRACEROUTE_APP),
        meshLogRepository.getLogsByPort(PortNum.NEIGHBORINFO_APP),
        nodeRepository.ourNodeInfo.map { it?.num }.distinctUntilChanged(),
    ) { traceroutes, neighbours, ourNodeNum ->
        buildMeshLinks((traceroutes + neighbours).flatMap { it.linkReadings(ourNodeNum) })
    }
        .flowOn(dispatchers.default)
}
