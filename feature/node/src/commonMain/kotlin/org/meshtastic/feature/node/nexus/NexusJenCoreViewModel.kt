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
package org.meshtastic.feature.node.nexus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.model.Node
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.UiText
import org.meshtastic.core.resources.nexus_channel_missing
import org.meshtastic.core.resources.nexus_command_refused
import org.meshtastic.core.resources.nexus_command_sent
import org.meshtastic.core.ui.util.SnackbarManager
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.domain.usecase.NexusCommandSendResult
import org.meshtastic.feature.node.domain.usecase.ObserveNexusExchangesUseCase
import org.meshtastic.feature.node.domain.usecase.SendNexusCommandUseCase
import org.meshtastic.feature.node.model.JenCoreAdvertTag
import org.meshtastic.feature.node.model.JenCoreAdvertType
import org.meshtastic.feature.node.model.JenCoreFloodLimits
import org.meshtastic.feature.node.model.JenCoreIdentity
import org.meshtastic.feature.node.model.JenCorePart
import org.meshtastic.feature.node.model.JenCoreReading
import org.meshtastic.feature.node.model.JenCoreRegions
import org.meshtastic.feature.node.model.JenCoreRemoteAccess
import org.meshtastic.feature.node.model.JenCoreRoom
import org.meshtastic.feature.node.model.JenCoreStatus
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.dispatchPrefix
import org.meshtastic.feature.node.model.jenCoreExchanges
import org.meshtastic.feature.node.model.jenCoreReadings
import org.meshtastic.feature.node.model.jenCoreRefreshFor
import org.meshtastic.feature.node.model.parseJenCoreAccess
import org.meshtastic.feature.node.model.parseJenCoreAdvertTag
import org.meshtastic.feature.node.model.parseJenCoreAdvertType
import org.meshtastic.feature.node.model.parseJenCoreFloodLimits
import org.meshtastic.feature.node.model.parseJenCoreIdentity
import org.meshtastic.feature.node.model.parseJenCoreRegions
import org.meshtastic.feature.node.model.parseJenCoreRoom
import org.meshtastic.feature.node.model.parseJenCoreStatus

/**
 * What the MeshCore settings screen shows. The forms work against one node's answers, so [regions], [identity] and
 * [flood] are only set when exactly one node answered; [statuses] keeps every node's status so a group can be compared.
 */
data class NexusJenCoreUiState(
    val target: NexusTarget = NexusTarget.Local,
    val statuses: List<JenCoreReading<JenCoreStatus>> = emptyList(),
    val regions: JenCoreReading<JenCoreRegions>? = null,
    val identity: JenCoreReading<JenCoreIdentity>? = null,
    val flood: JenCoreReading<JenCoreFloodLimits>? = null,
    val advertType: JenCoreReading<JenCoreAdvertType>? = null,
    val advertTag: JenCoreReading<JenCoreAdvertTag>? = null,
    val access: JenCoreReading<JenCorePart<JenCoreRemoteAccess>>? = null,
    val room: JenCoreReading<JenCorePart<JenCoreRoom>>? = null,
    /** The newest `JENCORE` commands for the target with their raw replies, so an unreadable answer is still seen. */
    val exchanges: List<NexusExchange> = emptyList(),
) {
    /** The status the switches show: only when exactly one node answered. */
    val status: JenCoreStatus?
        get() = statuses.singleOrNull()?.value

    /** A command for a group or for everyone is confirmed first: every node that hears it runs it. */
    val reachesMany: Boolean
        get() = target is NexusTarget.Group || target == NexusTarget.Broadcast
}

/** Reads and changes a node's MeshCore (OxiCore/JenCore) settings through Nexus text commands. */
@KoinViewModel
class NexusJenCoreViewModel(
    private val sendNexusCommandUseCase: SendNexusCommandUseCase,
    observeNexusExchanges: ObserveNexusExchangesUseCase,
    private val snackbarManager: SnackbarManager,
    /** The node to aim at on arrival, or 0 for the connected radio. */
    @InjectedParam initialNode: Int,
    private val resolveUiText: suspend (UiText) -> String = { it.resolve() },
) : ViewModel() {

    private val target = MutableStateFlow(if (initialNode == 0) NexusTarget.Local else NexusTarget.Device(initialNode))

    val uiState: StateFlow<NexusJenCoreUiState> =
        combine(target, observeNexusExchanges()) { target, exchanges ->
            NexusJenCoreUiState(
                target = target,
                statuses = jenCoreReadings(exchanges, target, ::parseJenCoreStatus),
                regions = jenCoreReadings(exchanges, target, ::parseJenCoreRegions).singleOrNull(),
                identity = jenCoreReadings(exchanges, target, ::parseJenCoreIdentity).singleOrNull(),
                flood = jenCoreReadings(exchanges, target, ::parseJenCoreFloodLimits).singleOrNull(),
                advertType = jenCoreReadings(exchanges, target, ::parseJenCoreAdvertType).singleOrNull(),
                advertTag = jenCoreReadings(exchanges, target, ::parseJenCoreAdvertTag).singleOrNull(),
                access = jenCoreReadings(exchanges, target, ::parseJenCoreAccess).singleOrNull(),
                room = jenCoreReadings(exchanges, target, ::parseJenCoreRoom).singleOrNull(),
                exchanges = jenCoreExchanges(exchanges, target).take(RECENT_EXCHANGES),
            )
        }
            .stateInWhileSubscribed(initialValue = NexusJenCoreUiState(target = target.value))

    /** Nodes to aim at: those that sent a message on the Nexus channel, most recent first. */
    val nodes: StateFlow<List<Node>> =
        observeNexusExchanges.senders().stateInWhileSubscribed(initialValue = emptyList())

    fun setTarget(next: NexusTarget) {
        target.value = next
    }

    /**
     * Sends [command] to the target. After a change to the connected radio the reading that shows it is asked for
     * again, so the switches follow what the radio says and not what was sent. A node over the mesh is not asked again
     * on its own: that would be a second packet on the air for every tap.
     */
    fun send(command: String) {
        val aimed = target.value
        viewModelScope.launch {
            sendAndReport("${aimed.dispatchPrefix()} $command")
            val refresh = jenCoreRefreshFor(command)?.takeIf { aimed == NexusTarget.Local } ?: return@launch
            // A gap so the radio has answered the change before the read arrives.
            delay(REFRESH_GAP_MILLIS)
            sendNexusCommandUseCase("${aimed.dispatchPrefix()} $refresh")
        }
    }

    private suspend fun sendAndReport(command: String) {
        val text =
            when (sendNexusCommandUseCase(command)) {
                NexusCommandSendResult.SENT -> Res.string.nexus_command_sent
                NexusCommandSendResult.REFUSED -> Res.string.nexus_command_refused
                NexusCommandSendResult.CHANNEL_MISSING -> Res.string.nexus_channel_missing
            }
        snackbarManager.showSnackbar(resolveUiText(UiText.Resource(text)))
    }

    private companion object {
        const val RECENT_EXCHANGES = 6
        const val REFRESH_GAP_MILLIS = 1_500L
    }
}
