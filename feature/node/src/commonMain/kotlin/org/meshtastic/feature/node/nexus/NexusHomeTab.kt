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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.nexus.nexusCompletions
import org.meshtastic.core.navigation.JenCoreRoute
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.adsb_desc
import org.meshtastic.core.resources.adsb_title
import org.meshtastic.core.resources.nexus_automation
import org.meshtastic.core.resources.nexus_automation_desc
import org.meshtastic.core.resources.nexus_channel_in_use
import org.meshtastic.core.resources.nexus_channel_none
import org.meshtastic.core.resources.nexus_config
import org.meshtastic.core.resources.nexus_console
import org.meshtastic.core.resources.nexus_console_hint
import org.meshtastic.core.resources.nexus_fake_position
import org.meshtastic.core.resources.nexus_fake_position_desc
import org.meshtastic.core.resources.nexus_favourite_add
import org.meshtastic.core.resources.nexus_favourite_remove
import org.meshtastic.core.resources.nexus_favourites
import org.meshtastic.core.resources.nexus_fleet_desc
import org.meshtastic.core.resources.nexus_fleet_title
import org.meshtastic.core.resources.nexus_groups
import org.meshtastic.core.resources.nexus_groups_desc
import org.meshtastic.core.resources.nexus_history
import org.meshtastic.core.resources.nexus_lists
import org.meshtastic.core.resources.nexus_lists_desc
import org.meshtastic.core.resources.nexus_node_lists
import org.meshtastic.core.resources.nexus_node_lists_desc
import org.meshtastic.core.resources.nexus_report_channel_stats
import org.meshtastic.core.resources.nexus_report_channel_stats_desc
import org.meshtastic.core.resources.nexus_report_chip_stats
import org.meshtastic.core.resources.nexus_report_chip_stats_desc
import org.meshtastic.core.resources.nexus_report_config_dump
import org.meshtastic.core.resources.nexus_report_config_dump_desc
import org.meshtastic.core.resources.nexus_report_firewall_stats
import org.meshtastic.core.resources.nexus_report_firewall_stats_desc
import org.meshtastic.core.resources.nexus_report_heap
import org.meshtastic.core.resources.nexus_report_heap_desc
import org.meshtastic.core.resources.nexus_report_hop_matrix
import org.meshtastic.core.resources.nexus_report_hop_matrix_desc
import org.meshtastic.core.resources.nexus_report_rl_buckets
import org.meshtastic.core.resources.nexus_report_rl_buckets_desc
import org.meshtastic.core.resources.nexus_tool_config_desc
import org.meshtastic.core.resources.nexus_tools
import org.meshtastic.core.resources.send
import org.meshtastic.core.resources.send_later
import org.meshtastic.core.resources.send_later_desc
import org.meshtastic.core.ui.component.ListItem
import org.meshtastic.core.ui.component.NexusCompletionList
import org.meshtastic.core.ui.component.SendLaterDialog
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.NexusReportKind
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.dispatchPrefix

internal val NexusReportKind.titleRes: StringResource
    get() =
        when (this) {
            NexusReportKind.FIREWALL_STATS -> Res.string.nexus_report_firewall_stats

            NexusReportKind.HOP_MATRIX -> Res.string.nexus_report_hop_matrix

            NexusReportKind.CHIP_STATS -> Res.string.nexus_report_chip_stats

            NexusReportKind.CHANNEL_STATS -> Res.string.nexus_report_channel_stats

            NexusReportKind.HEAP -> Res.string.nexus_report_heap

            NexusReportKind.RL_BUCKETS -> Res.string.nexus_report_rl_buckets

            NexusReportKind.CONFIG_DUMP -> Res.string.nexus_report_config_dump

            NexusReportKind.MACROS,
            NexusReportKind.CRON,
            -> Res.string.nexus_automation
        }

private val NexusReportKind.summaryRes: StringResource
    get() =
        when (this) {
            NexusReportKind.FIREWALL_STATS -> Res.string.nexus_report_firewall_stats_desc

            NexusReportKind.HOP_MATRIX -> Res.string.nexus_report_hop_matrix_desc

            NexusReportKind.CHIP_STATS -> Res.string.nexus_report_chip_stats_desc

            NexusReportKind.CHANNEL_STATS -> Res.string.nexus_report_channel_stats_desc

            NexusReportKind.HEAP -> Res.string.nexus_report_heap_desc

            NexusReportKind.RL_BUCKETS -> Res.string.nexus_report_rl_buckets_desc

            NexusReportKind.CONFIG_DUMP -> Res.string.nexus_report_config_dump_desc

            NexusReportKind.MACROS,
            NexusReportKind.CRON,
            -> Res.string.nexus_automation_desc
        }

/** The reports that get their own entry on the home tab, in the order shown. */
private val HOME_REPORTS =
    listOf(
        NexusReportKind.FIREWALL_STATS,
        NexusReportKind.HOP_MATRIX,
        NexusReportKind.CHIP_STATS,
        NexusReportKind.CHANNEL_STATS,
        NexusReportKind.HEAP,
        NexusReportKind.RL_BUCKETS,
        NexusReportKind.CONFIG_DUMP,
    )

private const val RECENT_EXCHANGES = 20

/** A screen the home tab links to; [route] gets the node the tab is aimed at, or 0. */
private class HomeTool(val title: StringResource, val summary: StringResource, val route: (Int) -> JenCoreRoute)

private val HOME_TOOLS =
    listOf(
        HomeTool(Res.string.nexus_fleet_title, Res.string.nexus_fleet_desc) { JenCoreRoute.NexusFleet(it) },
        HomeTool(Res.string.nexus_lists, Res.string.nexus_lists_desc) { JenCoreRoute.NexusLists(it) },
        HomeTool(Res.string.nexus_node_lists, Res.string.nexus_node_lists_desc) { JenCoreRoute.NexusNodeLists(it) },
        HomeTool(Res.string.nexus_groups, Res.string.nexus_groups_desc) { JenCoreRoute.NexusGroups(it) },
        HomeTool(Res.string.send_later, Res.string.send_later_desc) { JenCoreRoute.NexusScheduled },
        HomeTool(Res.string.adsb_title, Res.string.adsb_desc) { JenCoreRoute.NexusAdsb },
    )

/**
 * The home of everything Nexus: which channel is in use, a command line with completion, the tools, and the latest
 * commands with their replies. [showFakePosition] stays false until the hidden features are unlocked.
 */
@Composable
internal fun NexusHomeTab(
    viewModel: NexusViewModel,
    showFakePosition: Boolean,
    onOpen: (JenCoreRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    val channelName by viewModel.channelName.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val favourites by viewModel.favourites.collectAsStateWithLifecycle()
    val nodeNum = (target as? NexusTarget.Device)?.num ?: 0

    LazyColumn(
        modifier = modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "channel") { ChannelLine(channelName) }
        item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
        item(key = "console") {
            NexusConsole(target, history, favourites, viewModel.consoleActions())
        }
        item(key = "tools") {
            Text(text = stringResource(Res.string.nexus_tools), style = MaterialTheme.typography.titleMedium)
        }
        item(key = "config") {
            ListItem(
                text = stringResource(Res.string.nexus_config),
                supportingText = stringResource(Res.string.nexus_tool_config_desc),
            ) {
                onOpen(JenCoreRoute.NexusConfig(nodeNum))
            }
        }
        items(HOME_REPORTS, key = { it.name }) { kind ->
            ListItem(text = stringResource(kind.titleRes), supportingText = stringResource(kind.summaryRes)) {
                onOpen(JenCoreRoute.NexusReport(kind.name, nodeNum))
            }
        }
        items(HOME_TOOLS, key = { it.title.key }) { tool ->
            ListItem(text = stringResource(tool.title), supportingText = stringResource(tool.summary)) {
                onOpen(tool.route(nodeNum))
            }
        }
        item(key = "automation") {
            ListItem(
                text = stringResource(Res.string.nexus_automation),
                supportingText = stringResource(Res.string.nexus_automation_desc),
            ) {
                onOpen(JenCoreRoute.NexusAutomation(nodeNum))
            }
        }
        if (showFakePosition) {
            item(key = "fakepos") {
                ListItem(
                    text = stringResource(Res.string.nexus_fake_position),
                    supportingText = stringResource(Res.string.nexus_fake_position_desc),
                ) {
                    onOpen(JenCoreRoute.NexusFakePosition(nodeNum))
                }
            }
        }
        if (exchanges.isNotEmpty()) {
            item(key = "replies") { NexusRepliesSection(exchanges.take(RECENT_EXCHANGES)) }
        }
    }
}

@Composable
private fun ChannelLine(channelName: String?) {
    if (channelName == null) {
        Text(
            text = stringResource(Res.string.nexus_channel_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    } else {
        Text(
            text = stringResource(Res.string.nexus_channel_in_use, channelName),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun NexusViewModel.consoleActions() =
    NexusConsoleActions(onSend = ::sendTyped, onSendLater = ::sendLater, onFavourite = ::setFavourite)

/** What the command line can do with the typed command. */
private class NexusConsoleActions(
    val onSend: (String) -> Unit,
    val onSendLater: (command: String, dueAt: Long) -> Unit,
    val onFavourite: (command: String, favourite: Boolean) -> Unit,
)

/**
 * A command line for the chosen target. What is typed is the command without its dispatch word, so the completion is
 * asked about the line as it will be sent. Sending needs no confirmation: the user typed the exact text.
 *
 * Starred and recent commands sit underneath; tapping one puts it in the field to look at before sending.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NexusConsole(
    target: NexusTarget,
    history: List<String>,
    favourites: List<String>,
    actions: NexusConsoleActions,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var askWhen by rememberSaveable { mutableStateOf(false) }
    // A stand-in dispatch word: the completion only needs to know the command word comes next.
    val completions = remember(text) { nexusCompletions("/nexus $text") }
    val typed = text.trim()
    val starred = typed in favourites
    val canSend = typed.isNotEmpty() && target.isReady
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NexusCompletionList(completions = completions, onPick = { text = it.insert })
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.replace("\n", " ") },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.nexus_console)) },
            supportingText = { Text(stringResource(Res.string.nexus_console_hint)) },
            prefix = { Text(text = "${target.dispatchPrefix()} ", fontFamily = FontFamily.Monospace) },
            singleLine = true,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    actions.onSend(typed)
                    text = ""
                },
                enabled = canSend,
            ) {
                Text(stringResource(Res.string.send))
            }
            OutlinedButton(onClick = { askWhen = true }, enabled = canSend) {
                Text(stringResource(Res.string.send_later))
            }
            OutlinedButton(onClick = { actions.onFavourite(typed, !starred) }, enabled = typed.isNotEmpty()) {
                Text(stringResource(if (starred) Res.string.nexus_favourite_remove else Res.string.nexus_favourite_add))
            }
        }
        CommandChips(Res.string.nexus_favourites, favourites, "★ ") { text = it }
        CommandChips(Res.string.nexus_history, history.filterNot { it in favourites }, "") { text = it }
    }
    if (askWhen) {
        SendLaterDialog(
            text = "${target.dispatchPrefix()} $typed",
            onPick = { dueAt ->
                askWhen = false
                actions.onSendLater(typed, dueAt)
                text = ""
            },
            onDismiss = { askWhen = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommandChips(title: StringResource, commands: List<String>, mark: String, onPick: (String) -> Unit) {
    if (commands.isEmpty()) return
    Column {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            commands.forEach { command ->
                AssistChip(
                    onClick = { onPick(command) },
                    label = {
                        Text(
                            text = mark + command,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}
