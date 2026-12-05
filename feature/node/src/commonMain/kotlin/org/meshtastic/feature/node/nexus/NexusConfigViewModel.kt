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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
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
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.NexusFleetDifference
import org.meshtastic.feature.node.model.NexusMaskKind
import org.meshtastic.feature.node.model.NexusMaskReading
import org.meshtastic.feature.node.model.NexusReportKind
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.dispatchPrefix
import org.meshtastic.feature.node.model.firewallDropCounts
import org.meshtastic.feature.node.model.nexusFleetDifferences
import org.meshtastic.feature.node.model.nexusMaskExchanges
import org.meshtastic.feature.node.model.nexusMaskReadings
import org.meshtastic.feature.node.model.nexusReportAnswers
import org.meshtastic.feature.node.model.parseFirewallStats
import org.meshtastic.feature.node.model.withBit

/**
 * What the Nexus config screen shows.
 *
 * [draft] is the mask being edited, or null when nothing is. [base] is the mask the edit started from: a node's own
 * reading, or null when the edit started from an empty mask without reading one.
 */
data class NexusConfigUiState(
    val target: NexusTarget = NexusTarget.Local,
    val kind: NexusMaskKind = NexusMaskKind.FEATURES,
    val readings: List<NexusMaskReading> = emptyList(),
    /** The newest commands about this mask and target with their raw replies, so an unreadable answer is still seen. */
    val exchanges: List<NexusExchange> = emptyList(),
    val base: Long? = null,
    val draft: Long? = null,
    /**
     * Packets dropped per firewall switch, by its name, from the target's newest firewall report; empty without one.
     */
    val dropCounts: Map<String, Long> = emptyMap(),
    /** The switches the answering nodes do not agree on, when more than one node answered. */
    val fleet: List<NexusFleetDifference> = emptyList(),
) {
    /** Drop counts belong to one node, so they are only offered when the target is one node. */
    val canRequestStats: Boolean
        get() = kind != NexusMaskKind.FEATURES && (target == NexusTarget.Local || target is NexusTarget.Device)

    /** The exact text a send would put on the Nexus channel, or null while nothing is being edited. */
    val writeCommand: String?
        get() = draft?.let { "${target.dispatchPrefix()} ${kind.writeCommand(it)}" }
}

/** Reads and writes a node's feature and firewall masks through Nexus text commands. */
@KoinViewModel
class NexusConfigViewModel(
    private val sendNexusCommandUseCase: SendNexusCommandUseCase,
    observeNexusExchanges: ObserveNexusExchangesUseCase,
    private val snackbarManager: SnackbarManager,
    /** The node to aim at on arrival, or 0 for the connected radio. */
    @InjectedParam initialNode: Int,
    private val resolveUiText: suspend (UiText) -> String = { it.resolve() },
) : ViewModel() {

    private val selection =
        MutableStateFlow(
            NexusConfigUiState(target = if (initialNode == 0) NexusTarget.Local else NexusTarget.Device(initialNode)),
        )

    val uiState: StateFlow<NexusConfigUiState> =
        combine(selection, observeNexusExchanges()) { state, exchanges ->
            val readings = nexusMaskReadings(exchanges, state.target, state.kind)
            val stats =
                nexusReportAnswers(exchanges, state.target, NexusReportKind.FIREWALL_STATS).firstOrNull()?.takeIf {
                    state.canRequestStats
                }
            state.copy(
                readings = readings,
                dropCounts = firewallDropCounts(parseFirewallStats(stats?.answer?.lines.orEmpty()), state.kind),
                fleet = nexusFleetDifferences(state.kind, readings),
                exchanges = nexusMaskExchanges(exchanges, state.target, state.kind).take(RECENT_EXCHANGES),
            )
        }
            .stateInWhileSubscribed(initialValue = selection.value)

    /** Nodes to aim at: those that sent a message on the Nexus channel, most recent first. */
    val nodes: StateFlow<List<Node>> =
        observeNexusExchanges.senders().stateInWhileSubscribed(initialValue = emptyList())

    /** Changing where or what discards an unsent edit: it was made against another node's or another mask's bits. */
    fun setTarget(target: NexusTarget) = selection.update { it.copy(target = target, base = null, draft = null) }

    fun setKind(kind: NexusMaskKind) = selection.update { it.copy(kind = kind, base = null, draft = null) }

    fun edit(reading: NexusMaskReading) = selection.update { it.copy(base = reading.mask, draft = reading.mask) }

    fun startEmpty() = selection.update { it.copy(base = null, draft = 0L) }

    fun discard() = selection.update { it.copy(base = null, draft = null) }

    fun toggle(bit: Int, on: Boolean) = selection.update { it.copy(draft = it.draft?.withBit(bit, on)) }

    fun request() = selection.value.let { send("${it.target.dispatchPrefix()} ${it.kind.readCommand}") }

    /** Asks the node for its firewall report, whose counters then show next to the switches. */
    fun requestStats() = send("${selection.value.target.dispatchPrefix()} ${NexusReportKind.FIREWALL_STATS.command}")

    /**
     * Sends the edited mask. The edit is closed afterwards: the node's acknowledgement carries the mask it now holds,
     * which shows up as a fresh reading, so what the screen shows next is what the node says, not what was sent.
     */
    fun sendDraft() {
        val command = selection.value.writeCommand ?: return
        discard()
        send(command)
    }

    private fun send(command: String) {
        viewModelScope.launch {
            val text =
                when (sendNexusCommandUseCase(command)) {
                    NexusCommandSendResult.SENT -> Res.string.nexus_command_sent
                    NexusCommandSendResult.REFUSED -> Res.string.nexus_command_refused
                    NexusCommandSendResult.CHANNEL_MISSING -> Res.string.nexus_channel_missing
                }
            snackbarManager.showSnackbar(resolveUiText(UiText.Resource(text)))
        }
    }

    private companion object {
        const val RECENT_EXCHANGES = 5
    }
}
