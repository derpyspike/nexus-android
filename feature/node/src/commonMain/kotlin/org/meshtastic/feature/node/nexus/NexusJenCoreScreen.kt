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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_config_send_to
import org.meshtastic.core.resources.nexus_jc_advert_name_line
import org.meshtastic.core.resources.nexus_jc_block_disc
import org.meshtastic.core.resources.nexus_jc_block_disc_text
import org.meshtastic.core.resources.nexus_jc_block_ping
import org.meshtastic.core.resources.nexus_jc_block_ping_text
import org.meshtastic.core.resources.nexus_jc_block_trace
import org.meshtastic.core.resources.nexus_jc_block_trace_text
import org.meshtastic.core.resources.nexus_jc_bridge
import org.meshtastic.core.resources.nexus_jc_bridge_off_note
import org.meshtastic.core.resources.nexus_jc_bridge_text
import org.meshtastic.core.resources.nexus_jc_contacts
import org.meshtastic.core.resources.nexus_jc_duplicates
import org.meshtastic.core.resources.nexus_jc_enabled
import org.meshtastic.core.resources.nexus_jc_enabled_text
import org.meshtastic.core.resources.nexus_jc_heard
import org.meshtastic.core.resources.nexus_jc_hybrid
import org.meshtastic.core.resources.nexus_jc_hybrid_line
import org.meshtastic.core.resources.nexus_jc_hybrid_text
import org.meshtastic.core.resources.nexus_jc_many
import org.meshtastic.core.resources.nexus_jc_not_read
import org.meshtastic.core.resources.nexus_jc_off
import org.meshtastic.core.resources.nexus_jc_on
import org.meshtastic.core.resources.nexus_jc_read_status
import org.meshtastic.core.resources.nexus_jc_relay
import org.meshtastic.core.resources.nexus_jc_relay_text
import org.meshtastic.core.resources.nexus_jc_relayed
import org.meshtastic.core.resources.nexus_jc_save_note
import org.meshtastic.core.resources.nexus_jc_status
import org.meshtastic.core.resources.nexus_jc_switches
import org.meshtastic.core.resources.nexus_jc_title
import org.meshtastic.core.resources.nexus_jc_trace_alert
import org.meshtastic.core.resources.nexus_jc_trace_alert_text
import org.meshtastic.core.resources.nexus_jc_warn_off
import org.meshtastic.core.resources.nexus_tier_save
import org.meshtastic.core.resources.nexus_tier_state_off
import org.meshtastic.core.resources.nexus_tier_state_on
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Refresh
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.JenCoreCommands
import org.meshtastic.feature.node.model.JenCoreReading
import org.meshtastic.feature.node.model.JenCoreStatus

/**
 * A node's MeshCore (OxiCore, or JenCore on Nexus) settings, for the connected radio, one node, a group or everyone:
 * what it is doing, its switches, path and flood limits, adverts, regions, identity and channels. A change to one node
 * goes out at once, as a tap on a switch should; one that many nodes would run, or that is hard to take back, is
 * confirmed first.
 */
@Composable
fun NexusJenCoreScreen(viewModel: NexusJenCoreViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }
    val ready = state.target.isReady
    val onCommand: (NexusPendingCommand) -> Unit = { command ->
        if (state.reachesMany || command.warnings.isNotEmpty()) pending = command else viewModel.send(command.command)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.nexus_jc_title),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
        bottomBar = { SaveBar(ready = ready, onSave = { onCommand(NexusPendingCommand(JenCoreCommands.SAVE)) }) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "target") {
                NexusConfigCard(title = stringResource(Res.string.nexus_config_send_to)) {
                    NexusTargetPicker(target = state.target, nodes = nodes, onTarget = viewModel::setTarget)
                }
            }
            item(key = "status") {
                StatusCard(state = state, ready = ready, onRead = { viewModel.send(JenCoreCommands.STATUS) })
            }
            if (state.statuses.size > 1) {
                items(state.statuses, key = { "status-${it.senderNum}" }) { reading -> NodeStatusCard(reading) }
            }
            item(key = "switches") { SwitchesCard(status = state.status, ready = ready, onCommand = onCommand) }
            item(key = "paths") { JenCorePathsCard(state, ready, viewModel::send, onCommand) }
            item(key = "adverts") { JenCoreAdvertsCard(state, ready, viewModel::send, onCommand) }
            item(key = "regions") { JenCoreRegionsCard(state.regions, ready, viewModel::send, onCommand) }
            item(key = "identity") { JenCoreIdentityCard(state.identity, ready, viewModel::send, onCommand) }
            item(key = "access") { JenCoreAccessCard(state, ready, viewModel::send, onCommand) }
            item(key = "room") { JenCoreRoomCard(state, ready, viewModel::send, onCommand) }
            item(key = "channels") { JenCoreChannelsCard(ready, onCommand) }
            if (state.exchanges.isNotEmpty()) item(key = "replies") { NexusRepliesSection(state.exchanges) }
        }
    }
    pending?.let { command ->
        NexusCommandConfirmDialog(
            pending = command,
            target = state.target,
            nodes = nodes,
            onConfirm = {
                pending = null
                viewModel.send(command.command)
            },
            onDismiss = { pending = null },
        )
    }
}

/** Stays at the bottom: most of what this screen changes sits in the node's memory until the vault is written. */
@Composable
internal fun SaveBar(ready: Boolean, onSave: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.nexus_jc_save_note),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onSave, enabled = ready) { Text(stringResource(Res.string.nexus_tier_save)) }
        }
    }
}

@Composable
private fun OnOffPill(on: Boolean, label: String? = null) {
    val scheme = MaterialTheme.colorScheme
    val state = stringResource(if (on) Res.string.nexus_tier_state_on else Res.string.nexus_tier_state_off)
    NexusPill(
        text = if (label == null) state else "$label $state",
        container = if (on) scheme.primary else scheme.surfaceVariant,
        content = if (on) scheme.onPrimary else scheme.onSurfaceVariant,
    )
}

/** The one node's status as numbers, or what to do to get one. */
@Composable
private fun StatusCard(state: NexusJenCoreUiState, ready: Boolean, onRead: () -> Unit) {
    val reading = state.statuses.singleOrNull()
    NexusConfigCard(
        title = reading?.senderName ?: stringResource(Res.string.nexus_jc_status),
        trailing = { reading?.let { OnOffPill(it.value.enabled) } },
    ) {
        when {
            reading != null -> StatusBody(reading.value)
            state.statuses.isEmpty() -> NexusNote(stringResource(Res.string.nexus_jc_not_read))
            else -> NexusNote(stringResource(Res.string.nexus_jc_many, state.statuses.size))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = reading?.let { DateFormatter.formatDateTime(it.time) }.orEmpty(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onRead, enabled = ready) {
                Icon(MeshtasticIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(Res.string.nexus_jc_read_status), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun StatusBody(status: JenCoreStatus) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(stringResource(Res.string.nexus_jc_heard), status.received.toString(), Modifier.weight(1f))
            StatTile(stringResource(Res.string.nexus_jc_duplicates), status.duplicates.toString(), Modifier.weight(1f))
            StatTile(stringResource(Res.string.nexus_jc_relayed), status.relayed.toString(), Modifier.weight(1f))
            StatTile(stringResource(Res.string.nexus_jc_contacts), status.contacts.toString(), Modifier.weight(1f))
        }
        NexusNote(stringResource(Res.string.nexus_jc_advert_name_line, status.name))
        NexusNote(stringResource(Res.string.nexus_jc_hybrid_line, status.hybrid))
        if (status.bridge == false) NexusNote(stringResource(Res.string.nexus_jc_bridge_off_note), error = true)
    }
}

/** One number with what it counts underneath. */
@Composable
internal fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier =
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** One of several nodes that answered: enough of its status to compare it with the others. */
@Composable
private fun NodeStatusCard(reading: JenCoreReading<JenCoreStatus>) {
    val status = reading.value
    NexusConfigCard(title = reading.senderName, trailing = { OnOffPill(status.enabled) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OnOffPill(status.relay, stringResource(Res.string.nexus_jc_relay))
            NexusPill(
                "${status.pathBytes} B",
                MaterialTheme.colorScheme.surfaceVariant,
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StatusBody(status)
    }
}

@Composable
private fun SwitchesCard(status: JenCoreStatus?, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val offWarning = stringResource(Res.string.nexus_jc_warn_off)
    fun plain(command: String) = onCommand(NexusPendingCommand(command))
    NexusConfigCard(title = stringResource(Res.string.nexus_jc_switches)) {
        ToggleRow(
            Res.string.nexus_jc_enabled.let { stringResource(it) },
            stringResource(Res.string.nexus_jc_enabled_text),
            status?.enabled,
            ready,
        ) { on ->
            onCommand(NexusPendingCommand(JenCoreCommands.enabled(on), if (on) emptyList() else listOf(offWarning)))
        }
        ToggleDivider()
        ToggleRow(
            stringResource(Res.string.nexus_jc_relay),
            stringResource(Res.string.nexus_jc_relay_text),
            status?.relay,
            ready,
        ) {
            plain(JenCoreCommands.relay(it))
        }
        // Nexus has no bridge switch: its status does not name one.
        if (status == null || status.bridge != null) {
            ToggleDivider()
            ToggleRow(
                stringResource(Res.string.nexus_jc_bridge),
                stringResource(Res.string.nexus_jc_bridge_text),
                status?.bridge,
                ready,
            ) {
                plain(JenCoreCommands.bridge(it))
            }
        }
        // A radio that said it has no hybrid syncword gets no switch for it; an unread one still does.
        if (status == null || status.hybridOn != null) {
            ToggleDivider()
            ToggleRow(
                stringResource(Res.string.nexus_jc_hybrid),
                stringResource(Res.string.nexus_jc_hybrid_text),
                status?.hybridOn,
                ready,
            ) {
                plain(JenCoreCommands.hybrid(it))
            }
        }
        ToggleDivider()
        ToggleRow(
            stringResource(Res.string.nexus_jc_trace_alert),
            stringResource(Res.string.nexus_jc_trace_alert_text),
            status?.traceAlert,
            ready,
        ) {
            plain(JenCoreCommands.traceAlert(it))
        }
        BlockSwitches(status, ready, ::plain)
    }
}

/** Which MeshCore requests the node leaves unanswered. */
@Composable
private fun BlockSwitches(status: JenCoreStatus?, ready: Boolean, onCommand: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleDivider()
        ToggleRow(
            stringResource(Res.string.nexus_jc_block_trace),
            stringResource(Res.string.nexus_jc_block_trace_text),
            status?.blockTrace,
            ready,
        ) {
            onCommand(JenCoreCommands.block("TRACE", it))
        }
        ToggleDivider()
        ToggleRow(
            stringResource(Res.string.nexus_jc_block_ping),
            stringResource(Res.string.nexus_jc_block_ping_text),
            status?.blockPing,
            ready,
        ) {
            onCommand(JenCoreCommands.block("PING", it))
        }
        ToggleDivider()
        ToggleRow(
            stringResource(Res.string.nexus_jc_block_disc),
            stringResource(Res.string.nexus_jc_block_disc_text),
            status?.blockDiscovery,
            ready,
        ) {
            onCommand(JenCoreCommands.block("DISC", it))
        }
    }
}

@Composable
private fun ToggleDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/**
 * A setting that is on or off. With a known [state] it is a switch; without one (nothing read, or several nodes
 * answered) a switch would show a state nobody reported, so there are two buttons that say what they send.
 */
@Composable
internal fun ToggleRow(title: String, text: String, state: Boolean?, enabled: Boolean, onSet: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            NexusNote(text)
        }
        if (state != null) {
            Switch(checked = state, onCheckedChange = onSet, enabled = enabled)
        } else {
            TextButton(onClick = { onSet(true) }, enabled = enabled) { Text(stringResource(Res.string.nexus_jc_on)) }
            TextButton(onClick = { onSet(false) }, enabled = enabled) { Text(stringResource(Res.string.nexus_jc_off)) }
        }
    }
}
