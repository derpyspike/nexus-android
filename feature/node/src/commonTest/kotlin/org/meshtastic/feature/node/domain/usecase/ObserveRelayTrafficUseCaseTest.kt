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
import kotlinx.coroutines.test.runTest
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.RelayDirectSender
import org.meshtastic.core.model.RelayNodeTraffic
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.testing.FakeMeshLogRepository
import org.meshtastic.proto.User
import kotlin.test.Test
import kotlin.test.assertEquals

class ObserveRelayTrafficUseCaseTest {

    private fun node(num: Int, hopsAway: Int = -1, lastHeard: Int = 0): Node = Node(
        num = num,
        user = User.Builder().also { wb -> wb.long_name = "Node$num" }.build(),
        hopsAway = hopsAway,
        lastHeard = lastHeard,
    )

    private fun traffic(relayNode: Int, count: Int) = RelayNodeTraffic(
        relayNode = relayNode,
        count = count,
        directCount = 0,
        avgRssi = null,
        minRssi = null,
        maxRssi = null,
        avgSnr = null,
        minSnr = null,
        maxSnr = null,
        avgFrequencyError = null,
        minFrequencyError = null,
        maxFrequencyError = null,
        lastHeard = 0,
    )

    private fun useCase(
        rows: List<RelayNodeTraffic>,
        direct: List<RelayDirectSender>,
        nodes: List<Node>,
        ourNode: Node? = null,
    ): ObserveRelayTrafficUseCase {
        val logs = FakeMeshLogRepository()
        logs.relayTraffic.value = rows
        logs.relayDirectSenders.value = direct
        val nodeRepository = mock<NodeRepository>()
        every { nodeRepository.nodeDBbyNum } returns MutableStateFlow(nodes.associateBy { it.num })
        every { nodeRepository.ourNodeInfo } returns MutableStateFlow(ourNode)
        return ObserveRelayTrafficUseCase(logs, nodeRepository)
    }

    @Test
    fun `shares add up against all heard packets`() = runTest {
        val stats = useCase(listOf(traffic(0xAB, 3), traffic(0x10, 1)), emptyList(), emptyList())(0).first()

        assertEquals(4, stats.total)
        assertEquals(listOf(75.0, 25.0), stats.relays.map { it.percent })
    }

    @Test
    fun `candidates are the nodes ending in the relay byte with direct evidence first`() = runTest {
        val proven = node(0x3AB, hopsAway = 2, lastHeard = 10)
        val inRange = node(0x1AB, hopsAway = 0, lastHeard = 50)
        val recent = node(0x2AB, hopsAway = 3, lastHeard = 900)
        val unknownHops = node(0x4AB, lastHeard = 999)
        val otherByte = node(0x1AC, hopsAway = 0, lastHeard = 999)

        val stats =
            useCase(
                rows = listOf(traffic(0xAB, 5)),
                direct = listOf(RelayDirectSender(relayNode = 0xAB, nodeNum = 0x3AB, count = 4)),
                nodes = listOf(recent, unknownHops, inRange, otherByte, proven),
            )(0)
                .first()

        val candidates = stats.relays.single().candidates
        assertEquals(listOf(0x3AB, 0x1AB, 0x2AB, 0x4AB), candidates.map { it.node.num })
        assertEquals(listOf(4, 0, 0, 0), candidates.map { it.directCount })
    }

    @Test
    fun `our own node is never offered as the relay`() = runTest {
        val ours = node(0x1AB, hopsAway = 0)
        val stats = useCase(listOf(traffic(0xAB, 1)), emptyList(), listOf(ours), ourNode = ours)(0).first()

        assertEquals(emptyList(), stats.relays.single().candidates)
    }
}
