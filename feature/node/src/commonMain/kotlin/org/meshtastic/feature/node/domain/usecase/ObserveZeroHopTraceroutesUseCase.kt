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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.koin.core.annotation.Single
import org.meshtastic.core.model.ZeroHopTracerouteBatch
import org.meshtastic.core.model.buildZeroHopTracerouteBatches
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.proto.PortNum

/**
 * Groups the traceroute logs from all nodes into zero-hop broadcast batches, newest first. Batches with no replies yet
 * are kept so the UI can show that the request went out and is waiting for answers.
 */
@Single
class ObserveZeroHopTraceroutesUseCase(
    private val meshLogRepository: MeshLogRepository,
    private val nodeRepository: NodeRepository,
) {
    operator fun invoke(): Flow<List<ZeroHopTracerouteBatch>> = combine(
        meshLogRepository.getLogsByPort(PortNum.TRACEROUTE_APP, maxItem = ZERO_HOP_LOG_LIMIT).onStart {
            emit(emptyList())
        },
        nodeRepository.ourNodeInfo.map { it?.num },
    ) { logs, ourNodeNum ->
        buildZeroHopTracerouteBatches(logs, ourNodeNum)
    }
        .distinctUntilChanged()

    private companion object {
        const val ZERO_HOP_LOG_LIMIT = 1000
    }
}
