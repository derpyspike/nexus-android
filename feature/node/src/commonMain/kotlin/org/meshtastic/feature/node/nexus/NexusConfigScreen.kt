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
@file:Suppress("TooManyFunctions")

package org.meshtastic.feature.node.nexus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.model.Node
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_config_about_drops
import org.meshtastic.core.resources.nexus_config_about_features
import org.meshtastic.core.resources.nexus_config_about_out_drops
import org.meshtastic.core.resources.nexus_config_all_off
import org.meshtastic.core.resources.nexus_config_bits_on
import org.meshtastic.core.resources.nexus_config_changes
import org.meshtastic.core.resources.nexus_config_discard
import org.meshtastic.core.resources.nexus_config_edit
import org.meshtastic.core.resources.nexus_config_masks_title
import org.meshtastic.core.resources.nexus_config_more
import org.meshtastic.core.resources.nexus_config_no_reading
import org.meshtastic.core.resources.nexus_config_request
import org.meshtastic.core.resources.nexus_config_request_stats
import org.meshtastic.core.resources.nexus_config_review
import org.meshtastic.core.resources.nexus_config_search
import org.meshtastic.core.resources.nexus_config_send_to
import org.meshtastic.core.resources.nexus_config_start_empty
import org.meshtastic.core.resources.nexus_config_tab_drops
import org.meshtastic.core.resources.nexus_config_tab_features
import org.meshtastic.core.resources.nexus_config_tab_out_drops
import org.meshtastic.core.resources.nexus_fleet
import org.meshtastic.core.resources.nexus_fleet_off
import org.meshtastic.core.resources.nexus_fleet_on
import org.meshtastic.core.resources.nexus_fleet_same
import org.meshtastic.core.resources.nexus_scan
import org.meshtastic.core.resources.nexus_sleep
import org.meshtastic.core.resources.nexus_tier_apply
import org.meshtastic.core.resources.nexus_tier_bar_note
import org.meshtastic.core.resources.nexus_tier_save
import org.meshtastic.core.resources.nexus_tool_teledia
import org.meshtastic.core.resources.nexus_tool_tier
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Search
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.JenCoreCommands
import org.meshtastic.feature.node.model.NexusFleetDifference
import org.meshtastic.feature.node.model.NexusMaskKind
import org.meshtastic.feature.node.model.NexusMaskReading
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.NexusTierCommands
import org.meshtastic.feature.node.model.formatNexusMask
import org.meshtastic.feature.node.model.hasBit

private val NexusConfigPage.tabRes: StringResource
    get() =
        when (this) {
            NexusConfigPage.FEATURES -> Res.string.nexus_config_tab_features
            NexusConfigPage.DROPS -> Res.string.nexus_config_tab_drops
            NexusConfigPage.OUT_DROPS -> Res.string.nexus_config_tab_out_drops
            NexusConfigPage.TIER -> Res.string.nexus_tool_tier
            NexusConfigPage.TELEDIA -> Res.string.nexus_tool_teledia
            NexusConfigPage.SCAN -> Res.string.nexus_scan
            NexusConfigPage.SLEEP -> Res.string.nexus_sleep
        }

private val NexusMaskKind.aboutRes: StringResource
    get() =
        when (this) {
            NexusMaskKind.FEATURES -> Res.string.nexus_config_about_features
            NexusMaskKind.DROPS -> Res.string.nexus_config_about_drops
            NexusMaskKind.OUT_DROPS -> Res.string.nexus_config_about_out_drops
        }

/** A group target needs its name before anything can be sent to it. */
internal val NexusTarget.isReady: Boolean
    get() = this !is NexusTarget.Group || name.isNotEmpty()

/**
 * A node's Nexus settings, for the connected radio, one node, a group or everyone: the feature and firewall masks as
 * switches, the LR2021 tier table, preset scans and sleep. Nothing that changes a node is sent without the confirmation
 * dialog.
 */
@Suppress("ViewModelForwarding")
@Composable
fun NexusConfigScreen(viewModel: NexusConfigViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    var confirming by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title =
                stringResource(
                    if (state.page.kind == null) state.page.tabRes else Res.string.nexus_config_masks_title,
                ),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
        bottomBar = {
            if (state.page == NexusConfigPage.TIER) {
                TierBar(ready = state.target.isReady, onCommand = { pending = it })
            } else if (state.page == NexusConfigPage.SLEEP) {
                SaveBar(
                    ready = state.target.isReady,
                    onSave = { pending = NexusPendingCommand(JenCoreCommands.SAVE) },
                )
            } else if (state.page.kind != null && state.draft != null) {
                ReviewBar(state = state, onReview = { confirming = true }, onDiscard = viewModel::discard)
            }
        },
    ) { padding ->
        ConfigPages(state, nodes, viewModel, onPending = { pending = it }, modifier = Modifier.padding(padding))
    }
    if (confirming) {
        NexusConfirmDialog(
            state = state,
            nodes = nodes,
            onConfirm = {
                confirming = false
                viewModel.sendDraft()
            },
            onDismiss = { confirming = false },
        )
    }
    pending?.let { command ->
        NexusCommandConfirmDialog(
            pending = command,
            target = state.target,
            nodes = nodes,
            onConfirm = {
                pending = null
                viewModel.sendCommand(command.command)
            },
            onDismiss = { pending = null },
        )
    }
}

/** The mask tabs (the tier table and the daily telemetry are screens of their own, without tabs) and the page. */
@Suppress("ViewModelForwarding")
@Composable
private fun ConfigPages(
    state: NexusConfigUiState,
    nodes: List<Node>,
    viewModel: NexusConfigViewModel,
    onPending: (NexusPendingCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val teleDiaData =
        if (state.page == NexusConfigPage.TELEDIA) {
            viewModel.teleDiaData.collectAsStateWithLifecycle().value
        } else {
            emptyList()
        }
    Column(modifier = modifier.fillMaxSize()) {
        if (state.page.kind != null) {
            PrimaryTabRow(selectedTabIndex = NexusConfigPage.masks.indexOf(state.page)) {
                NexusConfigPage.masks.forEach { page ->
                    Tab(
                        selected = state.page == page,
                        onClick = { viewModel.setPage(page) },
                        text = { Text(stringResource(page.tabRes), maxLines = 1) },
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "target") {
                NexusConfigCard(title = stringResource(Res.string.nexus_config_send_to)) {
                    NexusTargetPicker(target = state.target, nodes = nodes, onTarget = viewModel::setTarget)
                }
            }
            when (state.page) {
                NexusConfigPage.TIER ->
                    nexusTierItems(state = state, onRead = viewModel::sendCommand, onCommand = onPending)

                NexusConfigPage.TELEDIA ->
                    nexusTeleDiaItems(
                        state = state,
                        data = teleDiaData,
                        onRead = viewModel::sendCommand,
                        onCommand = onPending,
                    )

                NexusConfigPage.SCAN -> nexusScanItems(state = state, onCommand = onPending)

                NexusConfigPage.SLEEP ->
                    nexusSleepItems(state = state, onRead = viewModel::sendCommand, onCommand = onPending)

                else ->
                    maskItems(
                        state = state,
                        onRequest = viewModel::request,
                        onRequestStats = viewModel::requestStats,
                        onEdit = viewModel::edit,
                        onStartEmpty = viewModel::startEmpty,
                        onToggle = viewModel::toggle,
                    )
            }
        }
    }
}

/**
 * Stays at the bottom of the tier screen: every change to the table sits in the node's memory until it is applied, and
 * is gone after a reboot unless it is saved.
 */
@Composable
private fun TierBar(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.nexus_tier_bar_note),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = { onCommand(NexusPendingCommand(NexusTierCommands.APPLY)) },
                enabled = ready,
            ) {
                Text(stringResource(Res.string.nexus_tier_apply))
            }
            Button(onClick = { onCommand(NexusPendingCommand(NexusTierCommands.SAVE)) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_tier_save))
            }
        }
    }
}

/** Stays at the bottom while a mask is being edited: how much changed, and the way to send or drop it. */
@Composable
private fun ReviewBar(state: NexusConfigUiState, onReview: () -> Unit, onDiscard: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.nexus_config_changes, state.changeCount),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            TextButton(onClick = onDiscard) { Text(stringResource(Res.string.nexus_config_discard)) }
            Button(onClick = onReview, enabled = state.target.isReady) {
                Text(stringResource(Res.string.nexus_config_review))
            }
        }
    }
}

@Suppress("LongParameterList")
private fun LazyListScope.maskItems(
    state: NexusConfigUiState,
    onRequest: () -> Unit,
    onRequestStats: () -> Unit,
    onEdit: (NexusMaskReading) -> Unit,
    onStartEmpty: () -> Unit,
    onToggle: (Int, Boolean) -> Unit,
) {
    val draft = state.draft
    if (draft == null) {
        item(key = "request") {
            RequestBlock(state = state, onRequest = onRequest, onStartEmpty = onStartEmpty, onStats = onRequestStats)
        }
        items(state.readings, key = { it.senderNum }) { reading ->
            ReadingCard(kind = state.kind, reading = reading, onEdit = { onEdit(reading) })
        }
        if (state.readings.size > 1) item(key = "fleet") { FleetCard(state.readings.size, state.fleet) }
        if (state.exchanges.isNotEmpty()) item(key = "replies") { NexusRepliesSection(state.exchanges) }
    } else {
        item(key = "summary") { MaskSummary(base = state.base, draft = draft, changes = state.changeCount) }
        item(key = "editor") {
            MaskEditor(state = state, draft = draft, onToggle = onToggle)
        }
    }
}

/**
 * The search box and the switches. They share one list item so the typed text lives next to what it filters; the groups
 * are short (a mask has at most 64 bits).
 */
@Composable
private fun MaskEditor(state: NexusConfigUiState, draft: Long, onToggle: (Int, Boolean) -> Unit) {
    var query by rememberSaveable(state.kind) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            leadingIcon = { Icon(MeshtasticIcons.Search, contentDescription = null) },
            placeholder = { Text(stringResource(Res.string.nexus_config_search)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        MaskGroups(
            kind = state.kind,
            base = state.base,
            draft = draft,
            query = query,
            dropCounts = state.dropCounts,
            onToggle = onToggle,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequestBlock(
    state: NexusConfigUiState,
    onRequest: () -> Unit,
    onStartEmpty: () -> Unit,
    onStats: () -> Unit,
) {
    NexusConfigCard(title = stringResource(state.page.tabRes)) {
        NexusNote(stringResource(state.kind.aboutRes))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRequest, enabled = state.target.isReady) {
                Text(stringResource(Res.string.nexus_config_request))
            }
            OutlinedButton(onClick = onStartEmpty, enabled = state.target.isReady) {
                Text(stringResource(Res.string.nexus_config_start_empty))
            }
            if (state.canRequestStats) {
                OutlinedButton(onClick = onStats) { Text(stringResource(Res.string.nexus_config_request_stats)) }
            }
        }
        if (state.readings.isEmpty()) NexusNote(stringResource(Res.string.nexus_config_no_reading))
    }
}

/** Where the answering nodes disagree: each switch that is not the same everywhere, with who has it on and off. */
@Composable
private fun FleetCard(nodeCount: Int, differences: List<NexusFleetDifference>, modifier: Modifier = Modifier) {
    NexusConfigCard(title = stringResource(Res.string.nexus_fleet), modifier = modifier) {
        if (differences.isEmpty()) NexusNote(stringResource(Res.string.nexus_fleet_same, nodeCount))
        differences.forEach { difference ->
            Column {
                Text(
                    text = difference.bit.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = stringResource(Res.string.nexus_fleet_on, difference.on.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                )
                NexusNote(stringResource(Res.string.nexus_fleet_off, difference.off.joinToString(", ")))
            }
        }
    }
}

/** The mask one node last reported: how much of it is on, which switches, and the way into editing it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingCard(kind: NexusMaskKind, reading: NexusMaskReading, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val bits = kind.bitsFor(reading.mask)
    val on = bits.filter { reading.mask.hasBit(it.bit) }
    NexusConfigCard(
        title = reading.senderName,
        trailing = {
            NexusPill(
                stringResource(Res.string.nexus_config_bits_on, on.size, bits.size),
                if (on.isEmpty()) scheme.surfaceVariant else scheme.primary,
                if (on.isEmpty()) scheme.onSurfaceVariant else scheme.onPrimary,
            )
        },
    ) {
        if (on.isEmpty()) NexusNote(stringResource(Res.string.nexus_config_all_off))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            on.take(SHOWN_BITS).forEach { bit ->
                NexusPill(
                    bit.name,
                    if (bit.risky) scheme.errorContainer else scheme.secondaryContainer,
                    if (bit.risky) scheme.onErrorContainer else scheme.onSecondaryContainer,
                )
            }
            if (on.size > SHOWN_BITS) {
                NexusPill(
                    stringResource(Res.string.nexus_config_more, on.size - SHOWN_BITS),
                    scheme.surfaceVariant,
                    scheme.onSurfaceVariant,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "0x${formatNexusMask(reading.mask)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = DateFormatter.formatDateTime(reading.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = onEdit) { Text(stringResource(Res.string.nexus_config_edit)) }
        }
    }
}

private const val SHOWN_BITS = 8
