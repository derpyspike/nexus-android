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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.Node
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.nexus_config_confirm_target
import org.meshtastic.core.resources.nexus_confirm_title
import org.meshtastic.core.resources.nexus_report_page_gap
import org.meshtastic.core.resources.nexus_report_partial
import org.meshtastic.core.resources.nexus_warn_many_nodes
import org.meshtastic.core.resources.request
import org.meshtastic.core.resources.send
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.feature.node.model.NexusAssembledAnswer
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.NexusTextPart
import org.meshtastic.feature.node.model.dispatchPrefix

/** The frame every Nexus sub-screen shares: a titled bar with a way back. */
@Composable
internal fun NexusScaffold(
    title: String,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = title,
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
    ) { padding ->
        content(Modifier.padding(padding))
    }
}

/** A command waiting for the user's yes: what it is, with whatever could go wrong in red. */
internal data class NexusPendingCommand(val command: String, val warnings: List<String> = emptyList())

/**
 * The last stop before a command that changes something: who gets it, the exact text, and the warnings in red. A group
 * or broadcast target always adds the warning that every receiving node runs it.
 */
@Composable
internal fun NexusCommandConfirmDialog(
    pending: NexusPendingCommand,
    target: NexusTarget,
    nodes: List<Node>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val many = target is NexusTarget.Group || target == NexusTarget.Broadcast
    val warnings = pending.warnings + listOfNotNull(stringResource(Res.string.nexus_warn_many_nodes).takeIf { many })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.nexus_confirm_title)) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(Res.string.nexus_config_confirm_target, targetLabel(target, nodes)))
                    Text(text = "${target.dispatchPrefix()} ${pending.command}", fontFamily = FontFamily.Monospace)
                    warnings.forEach { Text(text = it, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(Res.string.send),
                    color =
                    if (warnings.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** An answer exactly as it arrived, in order, with the place of each lost page marked in red. */
@Composable
internal fun NexusRawText(parts: List<NexusTextPart>, modifier: Modifier = Modifier) {
    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.forEach { part ->
                when (part) {
                    is NexusTextPart.Text ->
                        Text(
                            text = part.text.trimEnd(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )

                    is NexusTextPart.Gap ->
                        Text(
                            text = stringResource(Res.string.nexus_report_page_gap, part.pages.joinToString(", ")),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                }
            }
        }
    }
}

/**
 * One node's answer as a card: who said it, a note on the right, a red line for lost pages, rows, then the raw text.
 */
@Composable
internal fun NexusAnswerCard(
    answer: NexusAssembledAnswer,
    trailing: String,
    modifier: Modifier = Modifier,
    rows: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(
                    text = answer.senderName,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(text = trailing, style = MaterialTheme.typography.labelSmall)
            }
            if (answer.missingPages.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.nexus_report_partial, answer.missingPages.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            rows()
            NexusRawText(answer.parts)
        }
    }
}

/** A section's title with its own Request button. */
@Composable
internal fun NexusSectionHeader(title: String, enabled: Boolean, onRequest: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Button(onClick = onRequest, enabled = enabled) { Text(stringResource(Res.string.request)) }
    }
}

/** A quiet explanatory line under a title. */
@Composable
internal fun NexusNote(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
