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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_hide_raw
import org.meshtastic.core.resources.jencore_show_raw
import org.meshtastic.core.resources.nexus_report_compare
import org.meshtastic.core.resources.nexus_report_compare_hide
import org.meshtastic.core.resources.nexus_report_dump_private
import org.meshtastic.core.resources.nexus_report_no_previous
import org.meshtastic.core.resources.nexus_report_none
import org.meshtastic.core.resources.nexus_report_partial
import org.meshtastic.core.resources.nexus_report_raw
import org.meshtastic.core.resources.nexus_report_save
import org.meshtastic.core.resources.nexus_report_unread
import org.meshtastic.core.resources.request
import org.meshtastic.core.ui.util.rememberSaveFileLauncher
import org.meshtastic.feature.node.model.NexusAssembledAnswer
import org.meshtastic.feature.node.model.NexusReportAnswer
import org.meshtastic.feature.node.model.NexusReportKind
import org.meshtastic.feature.node.model.NexusReportLayout
import org.meshtastic.feature.node.model.diffLines
import org.meshtastic.feature.node.model.hasLayout
import org.meshtastic.feature.node.model.latestPerSender
import org.meshtastic.feature.node.model.nexusReportAnswers
import org.meshtastic.feature.node.model.nexusReportLayout

/**
 * Asks a node for one of the firmware's reports and shows each node's newest answer: laid out when its rows have the
 * shape this app knows, and always as the raw text underneath, so nothing a node said is ever hidden by a misreading.
 */
@Composable
fun NexusReportScreen(
    viewModel: NexusViewModel,
    kind: NexusReportKind,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    val answers = remember(exchanges, target, kind) { nexusReportAnswers(exchanges, target, kind) }
    val latest = remember(answers) { answers.latestPerSender() }

    NexusScaffold(title = stringResource(kind.titleRes), onNavigateUp = onNavigateUp, modifier = modifier) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
            item(key = "request") {
                Button(onClick = { viewModel.send(kind.command) }, enabled = target.isReady) {
                    Text(stringResource(Res.string.request))
                }
            }
            if (latest.isEmpty()) {
                item(key = "none") {
                    Text(
                        text = stringResource(Res.string.nexus_report_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(latest, key = { it.answer.senderNum }) { report ->
                val previous = answers.firstOrNull {
                    it.answer.senderNum == report.answer.senderNum && it.exchangeUuid != report.exchangeUuid
                }
                ReportCard(kind = kind, report = report, previous = previous, onSave = viewModel::saveText)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportCard(
    kind: NexusReportKind,
    report: NexusReportAnswer,
    previous: NexusReportAnswer?,
    onSave: (CommonUri, String) -> Unit,
) {
    val answer = report.answer
    var comparing by rememberSaveable(report.exchangeUuid) { mutableStateOf(false) }
    val save = rememberSaveFileLauncher { uri -> onSave(uri, answer.text) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = answer.senderName, style = MaterialTheme.typography.titleSmall)
            Text(
                text = DateFormatter.formatDateTime(answer.time),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (answer.missingPages.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.nexus_report_partial, answer.missingPages.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            val layout = remember(kind, answer) { nexusReportLayout(kind, answer) }
            // With a table, heat map or bars above it, the raw text only doubles the card; it opens on demand.
            var showRaw by rememberSaveable(answer.time, layout == null) { mutableStateOf(layout == null) }
            when (layout) {
                is NexusReportLayout.Counters -> NexusCounterTable(layout.counters)

                is NexusReportLayout.HopMatrix -> NexusHopMatrix(layout.rows)

                is NexusReportLayout.Shares -> NexusShareBars(layout.shares)

                null ->
                    if (kind.hasLayout) {
                        Text(
                            text = stringResource(Res.string.nexus_report_unread),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
            }
            RawToggle(shown = showRaw, onToggle = { showRaw = !showRaw })
            if (showRaw) NexusRawText(answer.parts)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { save(fileName(kind, answer), "text/plain") }) {
                    Text(stringResource(Res.string.nexus_report_save))
                }
                TextButton(onClick = { comparing = !comparing }) {
                    Text(
                        stringResource(
                            if (comparing) Res.string.nexus_report_compare_hide else Res.string.nexus_report_compare,
                        ),
                    )
                }
            }
            if (kind == NexusReportKind.CONFIG_DUMP) {
                Text(
                    text = stringResource(Res.string.nexus_report_dump_private),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (comparing) Comparison(answer, previous?.answer)
        }
    }
}

@Composable
private fun Comparison(current: NexusAssembledAnswer, previous: NexusAssembledAnswer?) {
    if (previous == null) {
        Text(
            text = stringResource(Res.string.nexus_report_no_previous),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Text(
        text = "${DateFormatter.formatDateTime(previous.time)} → ${DateFormatter.formatDateTime(current.time)}",
        style = MaterialTheme.typography.labelSmall,
    )
    NexusDiffView(remember(current, previous) { diffLines(previous.lines, current.lines) })
}

private fun fileName(kind: NexusReportKind, answer: NexusAssembledAnswer): String {
    val safeName = answer.senderName.filter { it.isLetterOrDigit() }.ifEmpty { "node" }
    return "nexus-${kind.name.lowercase()}-$safeName-${answer.time}.txt"
}

/** The "Raw text" label with its show/hide button. */
@Composable
private fun RawToggle(shown: Boolean, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.nexus_report_raw),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onToggle) {
            Text(stringResource(if (shown) Res.string.jencore_hide_raw else Res.string.jencore_show_raw))
        }
    }
}
