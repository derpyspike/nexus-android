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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
import org.meshtastic.feature.node.model.NexusPresetScanReading
import org.meshtastic.feature.node.model.NexusReportKind
import org.meshtastic.feature.node.model.NexusSleepState
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.NexusTeleDiaMessage
import org.meshtastic.feature.node.model.NexusTeleDiaReading
import org.meshtastic.feature.node.model.NexusTierAnswer
import org.meshtastic.feature.node.model.NexusTierOverrides
import org.meshtastic.feature.node.model.NexusTierReading
import org.meshtastic.feature.node.model.NexusTierStatus
import org.meshtastic.feature.node.model.dispatchPrefix
import org.meshtastic.feature.node.model.firewallDropCounts
import org.meshtastic.feature.node.model.nexusFleetDifferences
import org.meshtastic.feature.node.model.nexusMaskChanges
import org.meshtastic.feature.node.model.nexusMaskExchanges
import org.meshtastic.feature.node.model.nexusMaskReadings
import org.meshtastic.feature.node.model.nexusReportAnswers
import org.meshtastic.feature.node.model.nexusScanExchanges
import org.meshtastic.feature.node.model.nexusScanReadings
import org.meshtastic.feature.node.model.nexusSleepExchanges
import org.meshtastic.feature.node.model.nexusSleepState
import org.meshtastic.feature.node.model.nexusTeleDiaExchanges
import org.meshtastic.feature.node.model.nexusTeleDiaReadings
import org.meshtastic.feature.node.model.nexusTierExchanges
import org.meshtastic.feature.node.model.nexusTierOverrides
import org.meshtastic.feature.node.model.nexusTierReadings
import org.meshtastic.feature.node.model.parseFirewallStats
import org.meshtastic.feature.node.model.withBit

/**
 * The pages of the Nexus config screen: the three masks, which share a screen with tabs, and the LR2021 tier table and
 * the daily telemetry, which are screens of their own.
 */
enum class NexusConfigPage(val kind: NexusMaskKind?) {
    FEATURES(NexusMaskKind.FEATURES),
    DROPS(NexusMaskKind.DROPS),
    OUT_DROPS(NexusMaskKind.OUT_DROPS),
    TIER(null),
    TELEDIA(null),
    SCAN(null),
    SLEEP(null),
    ;

    companion object {
        /** The mask pages, in tab order. */
        val masks: List<NexusConfigPage> = entries.filter { it.kind != null }

        /** The page a route names; anything unknown opens the features. */
        fun fromName(name: String): NexusConfigPage = entries.firstOrNull { it.name == name } ?: FEATURES
    }
}

/**
 * What the Nexus config screen shows.
 *
 * [draft] is the mask being edited, or null when nothing is. [base] is the mask the edit started from: a node's own
 * reading, or null when the edit started from an empty mask without reading one.
 */
data class NexusConfigUiState(
    val target: NexusTarget = NexusTarget.Local,
    val page: NexusConfigPage = NexusConfigPage.FEATURES,
    /** The mask the mask pages work on; on the tier page it keeps the last one. */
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
    /** Each node's newest tier table for the target, newest first. */
    val tier: List<NexusTierReading> = emptyList(),
    /** The newest per-channel TX list a node reported, or null when none was read. */
    val tierOverrides: NexusTierOverrides? = null,
    /** Each node's newest daily telemetry status for the target, newest first. */
    val teleDia: List<NexusTeleDiaReading> = emptyList(),
    /** The preset scan results still in the conversation, newest first. */
    val scans: List<NexusPresetScanReading> = emptyList(),
    /** The sleep settings of the one node that answered, or null. */
    val sleep: NexusSleepState? = null,
) {
    /** The table the tier editor checks choices against: only when exactly one node answered with one. */
    val tierReference: NexusTierStatus?
        get() = (tier.singleOrNull()?.answer as? NexusTierAnswer.Table)?.status

    /** How many switches differ from what was read (or are on, when nothing was read). */
    val changeCount: Int
        get() = draft?.let { nexusMaskChanges(kind, base, it).size } ?: 0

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
    /** The name of the page to open on; see [NexusConfigPage.fromName]. */
    @InjectedParam initialPage: String,
    private val resolveUiText: suspend (UiText) -> String = { it.resolve() },
) : ViewModel() {

    private val selection =
        MutableStateFlow(
            NexusConfigPage.fromName(initialPage).let { page ->
                NexusConfigUiState(
                    target = if (initialNode == 0) NexusTarget.Local else NexusTarget.Device(initialNode),
                    page = page,
                    kind = page.kind ?: NexusMaskKind.FEATURES,
                )
            },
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
                tier = nexusTierReadings(exchanges, state.target),
                tierOverrides = nexusTierOverrides(exchanges, state.target),
                teleDia = nexusTeleDiaReadings(exchanges, state.target),
                scans = nexusScanReadings(exchanges, state.target),
                sleep = nexusSleepState(exchanges, state.target),
                exchanges =
                when (state.page) {
                    NexusConfigPage.TIER -> nexusTierExchanges(exchanges, state.target)
                    NexusConfigPage.TELEDIA -> nexusTeleDiaExchanges(exchanges, state.target)
                    NexusConfigPage.SCAN -> nexusScanExchanges(exchanges, state.target)
                    NexusConfigPage.SLEEP -> nexusSleepExchanges(exchanges, state.target)
                    else -> nexusMaskExchanges(exchanges, state.target, state.kind)
                }.take(RECENT_EXCHANGES),
            )
        }
            .stateInWhileSubscribed(initialValue = selection.value)

    /**
     * The TELEDIA messages decoded from the Nexus channel, newest first: from the chosen node only when the target is
     * one node, from everyone otherwise.
     */
    val teleDiaData: StateFlow<List<NexusTeleDiaMessage>> =
        combine(selection.map { it.target }.distinctUntilChanged(), observeNexusExchanges.teleDia()) {
                target,
                messages,
            ->
            if (target is NexusTarget.Device) messages.filter { it.senderNum == target.num } else messages
        }
            .stateInWhileSubscribed(initialValue = emptyList())

    /** Nodes to aim at: those that sent a message on the Nexus channel, most recent first. */
    val nodes: StateFlow<List<Node>> =
        observeNexusExchanges.senders().stateInWhileSubscribed(initialValue = emptyList())

    /** Changing where or what discards an unsent edit: it was made against another node's or another mask's bits. */
    fun setTarget(target: NexusTarget) = selection.update { it.copy(target = target, base = null, draft = null) }

    fun setPage(page: NexusConfigPage) = selection.update {
        it.copy(page = page, kind = page.kind ?: it.kind, base = null, draft = null)
    }

    /** Sends one command (a `TIER` or `TELEDIA` one) to the target, as it is. */
    fun sendCommand(command: String) = send("${selection.value.target.dispatchPrefix()} $command")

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
