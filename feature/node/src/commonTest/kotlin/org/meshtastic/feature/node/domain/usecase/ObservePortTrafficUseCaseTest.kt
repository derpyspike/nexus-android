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

import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.mock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.PortTrafficByNode
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.proto.User
import kotlin.test.Test
import kotlin.test.assertEquals

class ObservePortTrafficUseCaseTest {

    private fun node(num: Int): Node = Node(
        num = num,
        user = User.Builder().also { wb -> wb.long_name = "Node$num" }.build(),
    )

    @Test
    fun `aggregates ports and attaches node names`() = runTest {
        val meshLogRepository = mock<MeshLogRepository>()
        val nodeRepository = mock<NodeRepository>()
        every { meshLogRepository.getPortTraffic() } returns
            flowOf(
                listOf(
                    PortTrafficByNode(portNum = 1, nodeNum = 10, count = 4),
                    PortTrafficByNode(portNum = 1, nodeNum = 11, count = 2),
                    PortTrafficByNode(portNum = 67, nodeNum = 10, count = 1),
                ),
            )
        every { nodeRepository.nodeDBbyNum } returns MutableStateFlow(mapOf(10 to node(10), 11 to node(11)))

        val result = ObservePortTrafficUseCase(meshLogRepository, nodeRepository)().first()

        assertEquals(listOf(1, 67), result.map { it.portNum })
        assertEquals(6, result.first().total)
        assertEquals(listOf(10, 11), result.first().nodes.map { it.node.num })
        assertEquals(listOf(4, 2), result.first().nodes.map { it.count })
    }

    @Test
    fun `drops rows for nodes that are not in the node database`() = runTest {
        val meshLogRepository = mock<MeshLogRepository>()
        val nodeRepository = mock<NodeRepository>()
        every { meshLogRepository.getPortTraffic() } returns
            flowOf(listOf(PortTrafficByNode(portNum = 1, nodeNum = 99, count = 1)))
        every { nodeRepository.nodeDBbyNum } returns MutableStateFlow(emptyMap())

        val result = ObservePortTrafficUseCase(meshLogRepository, nodeRepository)().first()

        assertEquals(1, result.single().total)
        assertEquals(emptyList(), result.single().nodes)
    }
}
