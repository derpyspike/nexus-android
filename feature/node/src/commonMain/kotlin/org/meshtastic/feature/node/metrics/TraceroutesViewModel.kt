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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.jetbrains.compose.resources.StringResource
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.model.ZeroHopTracerouteBatch
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.ui.util.AlertManager
import org.meshtastic.core.ui.viewmodel.safeLaunch
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.detail.NodeRequestActions
import org.meshtastic.feature.node.domain.usecase.ObserveZeroHopTraceroutesUseCase
import org.meshtastic.proto.PortNum

/**
 * The Traceroutes screen: zero-hop broadcast replies grouped per request, traces other nodes ran to us, and the traces
 * this radio ran.
 */
@KoinViewModel
class TraceroutesViewModel(
    observeZeroHopTraceroutes: ObserveZeroHopTraceroutesUseCase,
    meshLogRepository: MeshLogRepository,
    private val nodeRepository: NodeRepository,
    private val nodeRequestActions: NodeRequestActions,
    private val alertManager: AlertManager,
) : ViewModel() {

    val batches: StateFlow<List<ZeroHopTracerouteBatch>> =
        observeZeroHopTraceroutes().stateInWhileSubscribed(emptyList())

    internal val history: StateFlow<TracerouteHistory> =
        combine(
            meshLogRepository.getOutgoingRequestLogs(PortNum.TRACEROUTE_APP).onStart { emit(emptyList()) },
            meshLogRepository.getRemoteLogsOnPort(PortNum.TRACEROUTE_APP).onStart { emit(emptyList()) },
            nodeRepository.ourNodeInfo.map { it?.num }.distinctUntilChanged(),
            batches.map { list -> list.flatMap { it.replies }.map { it.logUuid }.toSet() }.distinctUntilChanged(),
        ) { requests, remote, ourNum, zeroHopReplies ->
            buildTracerouteHistory(requests, remote, ourNum, zeroHopReplies)
        }
            .stateInWhileSubscribed(TracerouteHistory())

    val lastTraceRouteTime: StateFlow<Long?> = nodeRequestActions.lastTracerouteTime

    fun requestZeroHopTraceroute() =
        safeLaunch(tag = "requestZeroHopTraceroute") { nodeRequestActions.requestZeroHopTraceroute("") }

    fun getUser(nodeNum: Int) = nodeRepository.getUser(nodeNum)

    fun showLogDetail(titleRes: StringResource, annotatedMessage: AnnotatedString) {
        alertManager.showAlert(
            titleRes = titleRes,
            composableMessage = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SelectionContainer { Text(text = annotatedMessage) }
                }
            },
        )
    }
}
