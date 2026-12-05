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

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.domain.usecase.ObserveMeshLinksUseCase
import org.meshtastic.feature.node.model.GraphPoint
import org.meshtastic.feature.node.model.LinkSource
import org.meshtastic.feature.node.model.MeshLink
import org.meshtastic.feature.node.model.NodeLink
import org.meshtastic.feature.node.model.layoutMeshGraph
import org.meshtastic.feature.node.model.through

/** What the network graph draws: the links, where each node sits, and what to call it. */
data class MeshGraphState(
    val links: List<MeshLink> = emptyList(),
    val points: Map<Int, GraphPoint> = emptyMap(),
    val names: Map<Int, String> = emptyMap(),
    val ourNodeNum: Int? = null,
    val sources: Set<LinkSource> = LinkSource.entries.toSet(),
)

private const val SHORT_ID_DIGITS = 4

/** A node's short name, or the last four digits of its id when it has none. */
internal fun nodeLabel(num: Int, nodes: Map<Int, Node>): String =
    nodes[num]?.user?.short_name?.takeIf { it.isNotBlank() }
        ?: NodeAddress.numToDefaultId(num).takeLast(SHORT_ID_DIGITS)

@KoinViewModel
class MeshGraphViewModel(observeMeshLinks: ObserveMeshLinksUseCase, nodeRepository: NodeRepository) : ViewModel() {
    private val sources = MutableStateFlow(LinkSource.entries.toSet())

    val state: StateFlow<MeshGraphState> =
        combine(observeMeshLinks(), nodeRepository.nodeDBbyNum, nodeRepository.ourNodeInfo, sources) {
                all,
                nodes,
                ourNode,
                wanted,
            ->
            val links = all.filter { link -> link.sources.any { it in wanted } }
            val shown = links.flatMap { listOf(it.a, it.b) }.toSet()
            MeshGraphState(
                links = links,
                points = layoutMeshGraph(links, ourNode?.num),
                names = shown.associateWith { nodeLabel(it, nodes) },
                ourNodeNum = ourNode?.num,
                sources = wanted,
            )
        }
            .stateInWhileSubscribed(initialValue = MeshGraphState())

    /** Shows or hides the links known only from [source]; the last one stays on. */
    fun toggleSource(source: LinkSource) {
        val current = sources.value
        val changed = if (source in current) current - source else current + source
        if (changed.isNotEmpty()) sources.value = changed
    }
}

/** The links through one node, for its detail page. */
data class NodeLinksState(val links: List<NodeLink> = emptyList(), val names: Map<Int, String> = emptyMap())

@KoinViewModel
class NodeLinksViewModel(
    observeMeshLinks: ObserveMeshLinksUseCase,
    nodeRepository: NodeRepository,
    @InjectedParam private val nodeNum: Int,
) : ViewModel() {
    val state: StateFlow<NodeLinksState> =
        combine(observeMeshLinks().map { it.through(nodeNum) }, nodeRepository.nodeDBbyNum) { links, nodes ->
            NodeLinksState(links = links, names = links.associate { it.other to nodeLabel(it.other, nodes) })
        }
            .stateInWhileSubscribed(initialValue = NodeLinksState())
}
