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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import org.meshtastic.core.common.util.nowSeconds
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.delete
import org.meshtastic.core.resources.nexus_automation
import org.meshtastic.core.resources.nexus_automation_none
import org.meshtastic.core.resources.nexus_cron
import org.meshtastic.core.resources.nexus_cron_add
import org.meshtastic.core.resources.nexus_cron_command
import org.meshtastic.core.resources.nexus_cron_daily
import org.meshtastic.core.resources.nexus_cron_every
import org.meshtastic.core.resources.nexus_cron_mode_daily
import org.meshtastic.core.resources.nexus_cron_mode_once
import org.meshtastic.core.resources.nexus_cron_mode_period
import org.meshtastic.core.resources.nexus_cron_once
import org.meshtastic.core.resources.nexus_cron_value_daily
import org.meshtastic.core.resources.nexus_cron_value_once
import org.meshtastic.core.resources.nexus_cron_value_period
import org.meshtastic.core.resources.nexus_macro_command
import org.meshtastic.core.resources.nexus_macro_name
import org.meshtastic.core.resources.nexus_macro_run
import org.meshtastic.core.resources.nexus_macro_store
import org.meshtastic.core.resources.nexus_macros
import org.meshtastic.core.resources.nexus_report_partial
import org.meshtastic.core.resources.nexus_slots_used
import org.meshtastic.core.resources.nexus_warn_cron_slot
import org.meshtastic.core.resources.nexus_warn_delete
import org.meshtastic.core.resources.request
import org.meshtastic.feature.node.model.CRON_SLOTS
import org.meshtastic.feature.node.model.MACRO_SLOTS
import org.meshtastic.feature.node.model.NexusCronJob
import org.meshtastic.feature.node.model.NexusCronMode
import org.meshtastic.feature.node.model.NexusReportAnswer
import org.meshtastic.feature.node.model.NexusReportKind
import org.meshtastic.feature.node.model.cronAddCommand
import org.meshtastic.feature.node.model.dailyTime
import org.meshtastic.feature.node.model.latestPerSender
import org.meshtastic.feature.node.model.macroSetCommand
import org.meshtastic.feature.node.model.nexusReportAnswers
import org.meshtastic.feature.node.model.parseCronList
import org.meshtastic.feature.node.model.parseMacroList

/**
 * A node's stored macros and scheduled jobs: read with `MACRO LIST` and `CRON LIST`, changed one command at a time so
 * the firmware checks each change itself. The two lists are requested separately because the firmware pages one answer
 * at a time. Every change goes through the confirmation dialog.
 */
@Composable
fun NexusAutomationScreen(viewModel: NexusViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    val macros =
        remember(exchanges, target) { nexusReportAnswers(exchanges, target, NexusReportKind.MACROS).latestPerSender() }
    val jobs =
        remember(exchanges, target) { nexusReportAnswers(exchanges, target, NexusReportKind.CRON).latestPerSender() }
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }

    NexusScaffold(
        title = stringResource(Res.string.nexus_automation),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
            item(key = "macros") {
                SectionHeader(Res.string.nexus_macros, target.isReady) {
                    viewModel.send(NexusReportKind.MACROS.command)
                }
            }
            item(key = "macro-list") { MacroLists(macros, onCommand = { pending = it }) }
            item(key = "macro-form") { MacroForm(enabled = target.isReady, onCommand = { pending = it }) }
            item(key = "cron") {
                SectionHeader(Res.string.nexus_cron, target.isReady) { viewModel.send(NexusReportKind.CRON.command) }
            }
            item(key = "cron-list") { CronLists(jobs, onCommand = { pending = it }) }
            item(key = "cron-form") { CronForm(enabled = target.isReady, onCommand = { pending = it }) }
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

@Composable
private fun SectionHeader(title: StringResource, enabled: Boolean, onRequest: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(title),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        Button(onClick = onRequest, enabled = enabled) { Text(stringResource(Res.string.request)) }
    }
}

/** One node's list as a card: who, how full, the rows, and the raw answer the rows were read from. */
@Composable
private fun ListCard(report: NexusReportAnswer, used: Int, slots: Int, rows: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(
                    text = report.answer.senderName,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(Res.string.nexus_slots_used, used, slots),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (report.answer.missingPages.isNotEmpty()) {
                Text(
                    text =
                    stringResource(Res.string.nexus_report_partial, report.answer.missingPages.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            rows()
            NexusRawText(report.answer.parts)
        }
    }
}

@Composable
private fun EmptyHint() {
    Text(
        text = stringResource(Res.string.nexus_automation_none),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MacroLists(reports: List<NexusReportAnswer>, onCommand: (NexusPendingCommand) -> Unit) {
    val deleteWarning = stringResource(Res.string.nexus_warn_delete)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (reports.isEmpty()) EmptyHint()
        reports.forEach { report ->
            val macros = remember(report) { parseMacroList(report.answer.pagedLines) }
            ListCard(report = report, used = macros.size, slots = MACRO_SLOTS) {
                macros.forEach { macro ->
                    EntryRow(title = macro.name, detail = macro.command) {
                        TextButton(onClick = { onCommand(NexusPendingCommand("MR ${macro.name}")) }) {
                            Text(stringResource(Res.string.nexus_macro_run))
                        }
                        TextButton(
                            onClick = {
                                onCommand(NexusPendingCommand("MACRO DEL ${macro.name}", listOf(deleteWarning)))
                            },
                        ) {
                            Text(text = stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CronLists(reports: List<NexusReportAnswer>, onCommand: (NexusPendingCommand) -> Unit) {
    val warnings = listOf(stringResource(Res.string.nexus_warn_delete), stringResource(Res.string.nexus_warn_cron_slot))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (reports.isEmpty()) EmptyHint()
        reports.forEach { report ->
            val jobs = remember(report) { parseCronList(report.answer.pagedLines) }
            ListCard(report = report, used = jobs.size, slots = CRON_SLOTS) {
                jobs.forEach { job ->
                    EntryRow(title = "[${job.slot}] ${cronTiming(job)}", detail = job.command) {
                        TextButton(onClick = { onCommand(NexusPendingCommand("CRON REM ${job.slot}", warnings)) }) {
                            Text(text = stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun cronTiming(job: NexusCronJob): String = when (job.mode) {
    "PER" -> stringResource(Res.string.nexus_cron_every, job.value.toString())
    "SCH" -> stringResource(Res.string.nexus_cron_daily, job.dailyTime())
    else -> stringResource(Res.string.nexus_cron_once, job.value.toString())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryRow(title: String, detail: String, actions: @Composable () -> Unit) {
    Column {
        Text(text = title, style = MaterialTheme.typography.bodyMedium)
        Text(text = detail, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { actions() }
    }
}

@Composable
private fun MacroForm(enabled: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var command by rememberSaveable { mutableStateOf("") }
    val built = macroSetCommand(name, command)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(Res.string.nexus_macro_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            label = { Text(stringResource(Res.string.nexus_macro_command)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { built?.let { onCommand(NexusPendingCommand(it)) } },
            enabled = enabled && built != null,
        ) {
            Text(stringResource(Res.string.nexus_macro_store))
        }
    }
}

private val NexusCronMode.labelRes: StringResource
    get() =
        when (this) {
            NexusCronMode.PERIOD -> Res.string.nexus_cron_mode_period
            NexusCronMode.DAILY -> Res.string.nexus_cron_mode_daily
            NexusCronMode.ONCE -> Res.string.nexus_cron_mode_once
        }

private val NexusCronMode.valueRes: StringResource
    get() =
        when (this) {
            NexusCronMode.PERIOD -> Res.string.nexus_cron_value_period
            NexusCronMode.DAILY -> Res.string.nexus_cron_value_daily
            NexusCronMode.ONCE -> Res.string.nexus_cron_value_once
        }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CronForm(enabled: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    var mode by rememberSaveable { mutableStateOf(NexusCronMode.PERIOD) }
    var value by rememberSaveable { mutableStateOf("") }
    var command by rememberSaveable { mutableStateOf("") }
    val built = cronAddCommand(mode, value, command, nowSeconds)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusCronMode.entries.forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { mode = option },
                    label = { Text(stringResource(option.labelRes)) },
                )
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text(stringResource(mode.valueRes)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            label = { Text(stringResource(Res.string.nexus_cron_command)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { built?.let { onCommand(NexusPendingCommand(it)) } },
            enabled = enabled && built != null,
        ) {
            Text(stringResource(Res.string.nexus_cron_add))
        }
    }
}
