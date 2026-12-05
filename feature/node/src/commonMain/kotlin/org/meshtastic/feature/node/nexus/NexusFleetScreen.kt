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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_fleet_answered
import org.meshtastic.core.resources.nexus_fleet_ask_drops
import org.meshtastic.core.resources.nexus_fleet_ask_heap
import org.meshtastic.core.resources.nexus_fleet_ask_uptime
import org.meshtastic.core.resources.nexus_fleet_delay
import org.meshtastic.core.resources.nexus_fleet_drops
import org.meshtastic.core.resources.nexus_fleet_empty
import org.meshtastic.core.resources.nexus_fleet_health
import org.meshtastic.core.resources.nexus_fleet_heap
import org.meshtastic.core.resources.nexus_fleet_no_call
import org.meshtastic.core.resources.nexus_fleet_no_earlier
import org.meshtastic.core.resources.nexus_fleet_none_silent
import org.meshtastic.core.resources.nexus_fleet_note
import org.meshtastic.core.resources.nexus_fleet_roll_call
import org.meshtastic.core.resources.nexus_fleet_roll_call_at
import org.meshtastic.core.resources.nexus_fleet_silent
import org.meshtastic.core.resources.nexus_fleet_title
import org.meshtastic.core.resources.nexus_fleet_uptime
import org.meshtastic.core.resources.nexus_fleet_version_different
import org.meshtastic.core.resources.nexus_fleet_version_older
import org.meshtastic.core.resources.nexus_fleet_versions
import org.meshtastic.core.resources.nexus_warn_paged_many
import org.meshtastic.feature.node.model.NexusFleetRow
import org.meshtastic.feature.node.model.NexusQuery
import org.meshtastic.feature.node.model.NexusReportKind
import org.meshtastic.feature.node.model.NexusRollCall
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.NexusVersionStanding
import org.meshtastic.feature.node.model.nexusFleetRows
import org.meshtastic.feature.node.model.nexusRollCall

private const val MS_PER_SECOND = 1000f
private const val PERCENT = 100f
private const val SECONDS_PER_DAY = 86_400L
private const val SECONDS_PER_HOUR = 3_600L
private const val SECONDS_PER_MINUTE = 60L

/**
 * Every Nexus node that answered, side by side: a roll call, the firmware versions, and uptime, heap and drop share.
 * The screen never asks on its own. Each button sends one request, and the tables read the answers out of the log.
 */
@Composable
fun NexusFleetScreen(viewModel: NexusViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    val rows = remember(exchanges) { nexusFleetRows(exchanges) }
    val rollCall = remember(exchanges, target) { nexusRollCall(exchanges, target) }
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }
    val pagedWarning = stringResource(Res.string.nexus_warn_paged_many)
    val many = target is NexusTarget.Group || target == NexusTarget.Broadcast

    NexusScaffold(
        title = stringResource(Res.string.nexus_fleet_title),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
            item(key = "note") { NexusNote(stringResource(Res.string.nexus_fleet_note)) }
            item(key = "ask") {
                FleetButtons(
                    enabled = target.isReady,
                    onAsk = { viewModel.send(it.command) },
                    onAskDrops = {
                        val command = NexusReportKind.FIREWALL_STATS.command
                        if (many) {
                            pending = NexusPendingCommand(command, listOf(pagedWarning))
                        } else {
                            viewModel.send(command)
                        }
                    },
                )
            }
            item(key = "roll") { RollCallCard(rollCall) }
            item(key = "versions") { VersionsCard(rows) }
            item(key = "health") {
                Text(text = stringResource(Res.string.nexus_fleet_health), style = MaterialTheme.typography.titleMedium)
            }
            if (rows.isEmpty()) item(key = "empty") { NexusNote(stringResource(Res.string.nexus_fleet_empty)) }
            items(rows, key = { it.nodeNum }) { HealthRow(it) }
        }
    }
    pending?.let { command ->
        NexusCommandConfirmDialog(
            pending = command,
            target = target,
            nodes = nodes,
            onConfirm = {
                pending = null
                viewModel.send(command.command)
            },
            onDismiss = { pending = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FleetButtons(enabled: Boolean, onAsk: (NexusQuery) -> Unit, onAskDrops: () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onAsk(NexusQuery.VERSION) }, enabled = enabled) {
            Text(stringResource(Res.string.nexus_fleet_roll_call))
        }
        OutlinedButton(onClick = { onAsk(NexusQuery.UPTIME) }, enabled = enabled) {
            Text(stringResource(Res.string.nexus_fleet_ask_uptime))
        }
        OutlinedButton(onClick = { onAsk(NexusQuery.HEAP) }, enabled = enabled) {
            Text(stringResource(Res.string.nexus_fleet_ask_heap))
        }
        OutlinedButton(onClick = onAskDrops, enabled = enabled) {
            Text(stringResource(Res.string.nexus_fleet_ask_drops))
        }
    }
}

@Composable
private fun FleetCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
private fun RollCallCard(rollCall: NexusRollCall?) {
    FleetCard {
        Text(text = stringResource(Res.string.nexus_fleet_roll_call), style = MaterialTheme.typography.titleSmall)
        if (rollCall == null) {
            NexusNote(stringResource(Res.string.nexus_fleet_no_call))
        } else {
            RollCallBody(rollCall)
        }
    }
}

@Composable
private fun RollCallBody(rollCall: NexusRollCall) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NexusNote(stringResource(Res.string.nexus_fleet_roll_call_at, DateFormatter.formatDateTime(rollCall.sentAt)))
        Text(
            text = stringResource(Res.string.nexus_fleet_answered, rollCall.answered.size),
            style = MaterialTheme.typography.bodyMedium,
        )
        rollCall.answered.forEach { entry ->
            Row {
                Text(text = entry.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(
                    text =
                    stringResource(
                        Res.string.nexus_fleet_delay,
                        NumberFormatter.format(entry.delayMs / MS_PER_SECOND, 1),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
        when {
            rollCall.silent.isNotEmpty() ->
                NexusNote(
                    text =
                    stringResource(Res.string.nexus_fleet_silent, rollCall.silent.joinToString(", ") { it.name }),
                    error = true,
                )

            rollCall.earlierCalls == 0 -> NexusNote(stringResource(Res.string.nexus_fleet_no_earlier))

            else -> NexusNote(stringResource(Res.string.nexus_fleet_none_silent))
        }
    }
}

@Composable
private fun VersionsCard(rows: List<NexusFleetRow>) {
    val byVersion = rows.filter { it.version != null }.groupBy { it.version.orEmpty() }
    if (byVersion.isEmpty()) return
    FleetCard {
        Text(text = stringResource(Res.string.nexus_fleet_versions), style = MaterialTheme.typography.titleSmall)
        byVersion.forEach { (version, members) ->
            val standing = members.first().standing
            val mark =
                when (standing) {
                    NexusVersionStanding.OLDER -> stringResource(Res.string.nexus_fleet_version_older)
                    NexusVersionStanding.DIFFERENT -> stringResource(Res.string.nexus_fleet_version_different)
                    else -> null
                }
            Text(
                text = listOfNotNull(version, mark).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color =
                if (standing == NexusVersionStanding.OLDER) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            NexusNote(members.joinToString(", ") { it.name })
        }
    }
}

private fun uptimeText(seconds: Long): String {
    val days = seconds / SECONDS_PER_DAY
    val hours = seconds % SECONDS_PER_DAY / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    return "${days}d ${hours}h ${minutes}m"
}

@Composable
private fun HealthRow(row: NexusFleetRow) {
    FleetCard {
        Row {
            Text(text = row.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(
                text = row.version ?: "–",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
            )
        }
        val uptime = row.uptimeSeconds?.let { uptimeText(it) } ?: "–"
        Text(text = stringResource(Res.string.nexus_fleet_uptime, uptime), style = MaterialTheme.typography.bodySmall)
        Text(
            text = stringResource(Res.string.nexus_fleet_heap, row.heapPercent?.toString() ?: "–"),
            style = MaterialTheme.typography.bodySmall,
        )
        val share = row.dropShare?.let { NumberFormatter.format(it * PERCENT, 1) } ?: "–"
        Text(
            text =
            stringResource(
                Res.string.nexus_fleet_drops,
                share,
                row.dropped?.toString() ?: "–",
                row.processed?.toString() ?: "–",
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
