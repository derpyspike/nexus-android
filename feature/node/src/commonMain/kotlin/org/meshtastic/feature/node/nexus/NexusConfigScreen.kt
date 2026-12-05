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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import org.meshtastic.core.resources.nexus_config
import org.meshtastic.core.resources.nexus_config_discard
import org.meshtastic.core.resources.nexus_config_edit
import org.meshtastic.core.resources.nexus_config_no_reading
import org.meshtastic.core.resources.nexus_config_request
import org.meshtastic.core.resources.nexus_config_request_stats
import org.meshtastic.core.resources.nexus_config_review
import org.meshtastic.core.resources.nexus_config_start_empty
import org.meshtastic.core.resources.nexus_config_tab_drops
import org.meshtastic.core.resources.nexus_config_tab_features
import org.meshtastic.core.resources.nexus_config_tab_out_drops
import org.meshtastic.core.resources.nexus_fleet
import org.meshtastic.core.resources.nexus_fleet_off
import org.meshtastic.core.resources.nexus_fleet_on
import org.meshtastic.core.resources.nexus_fleet_same
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.NexusFleetDifference
import org.meshtastic.feature.node.model.NexusMaskKind
import org.meshtastic.feature.node.model.NexusMaskReading
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.formatNexusMask

private val NexusMaskKind.tabRes: StringResource
    get() =
        when (this) {
            NexusMaskKind.FEATURES -> Res.string.nexus_config_tab_features
            NexusMaskKind.DROPS -> Res.string.nexus_config_tab_drops
            NexusMaskKind.OUT_DROPS -> Res.string.nexus_config_tab_out_drops
        }

/** A group target needs its name before anything can be sent to it. */
internal val NexusTarget.isReady: Boolean
    get() = this !is NexusTarget.Group || name.isNotEmpty()

/**
 * Reads a node's feature or firewall mask, edits it as switches, and writes it back, for the connected radio, one node,
 * a group or everyone. Nothing is sent without the confirmation dialog.
 */
@Composable
fun NexusConfigScreen(viewModel: NexusConfigViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    var confirming by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.nexus_config),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = state.kind.ordinal) {
                NexusMaskKind.entries.forEach { kind ->
                    Tab(
                        selected = state.kind == kind,
                        onClick = { viewModel.setKind(kind) },
                        text = { Text(stringResource(kind.tabRes)) },
                    )
                }
            }
            NexusConfigBody(
                state = state,
                nodes = nodes,
                onTarget = viewModel::setTarget,
                onRequest = viewModel::request,
                onRequestStats = viewModel::requestStats,
                onEdit = viewModel::edit,
                onStartEmpty = viewModel::startEmpty,
                onToggle = viewModel::toggle,
                onDiscard = viewModel::discard,
                onReview = { confirming = true },
            )
        }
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
}

@Suppress("LongParameterList")
@Composable
private fun NexusConfigBody(
    state: NexusConfigUiState,
    nodes: List<Node>,
    onTarget: (NexusTarget) -> Unit,
    onRequest: () -> Unit,
    onRequestStats: () -> Unit,
    onEdit: (NexusMaskReading) -> Unit,
    onStartEmpty: () -> Unit,
    onToggle: (Int, Boolean) -> Unit,
    onDiscard: () -> Unit,
    onReview: () -> Unit,
) {
    val draft = state.draft
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "target") { NexusTargetPicker(target = state.target, nodes = nodes, onTarget = onTarget) }
        if (draft == null) {
            item(key = "request") {
                RequestRow(state = state, onRequest = onRequest, onStartEmpty = onStartEmpty, onStats = onRequestStats)
            }
            if (state.readings.isEmpty()) {
                item(key = "none") {
                    Text(
                        text = stringResource(Res.string.nexus_config_no_reading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.readings, key = { it.senderNum }) { reading ->
                ReadingCard(reading, onEdit = { onEdit(reading) })
            }
            if (state.readings.size > 1) item(key = "fleet") { FleetCard(state.readings.size, state.fleet) }
            if (state.exchanges.isNotEmpty()) item(key = "replies") { NexusRepliesSection(state.exchanges) }
        } else {
            item(key = "summary") { MaskSummary(base = state.base, draft = draft) }
            maskBitItems(
                kind = state.kind,
                base = state.base,
                draft = draft,
                dropCounts = state.dropCounts,
                onToggle = onToggle,
            )
            item(key = "actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onReview, enabled = state.target.isReady) {
                        Text(stringResource(Res.string.nexus_config_review))
                    }
                    TextButton(onClick = onDiscard) { Text(stringResource(Res.string.nexus_config_discard)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequestRow(
    state: NexusConfigUiState,
    onRequest: () -> Unit,
    onStartEmpty: () -> Unit,
    onStats: () -> Unit,
) {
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
}

/** Where the answering nodes disagree: each switch that is not the same everywhere, with who has it on and off. */
@Composable
private fun FleetCard(nodeCount: Int, differences: List<NexusFleetDifference>, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = stringResource(Res.string.nexus_fleet), style = MaterialTheme.typography.titleSmall)
            if (differences.isEmpty()) {
                Text(
                    text = stringResource(Res.string.nexus_fleet_same, nodeCount),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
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
                    Text(
                        text = stringResource(Res.string.nexus_fleet_off, difference.off.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The mask one node last reported, with the way into editing it. */
@Composable
private fun ReadingCard(reading: NexusMaskReading, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = reading.senderName, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "0x${formatNexusMask(reading.mask)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = DateFormatter.formatDateTime(reading.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onEdit) { Text(stringResource(Res.string.nexus_config_edit)) }
        }
    }
}
