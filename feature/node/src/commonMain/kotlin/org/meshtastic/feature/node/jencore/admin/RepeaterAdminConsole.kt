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
@file:OptIn(ExperimentalLayoutApi::class)

package org.meshtastic.feature.node.jencore.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.model.MESHCORE_MAX_CLI_BYTES
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.meshcore_admin_command
import org.meshtastic.core.resources.meshcore_admin_command_bytes
import org.meshtastic.core.resources.meshcore_admin_confirm_lockout
import org.meshtastic.core.resources.meshcore_admin_confirm_text
import org.meshtastic.core.resources.meshcore_admin_confirm_title
import org.meshtastic.core.resources.meshcore_admin_console
import org.meshtastic.core.resources.meshcore_admin_console_hint
import org.meshtastic.core.resources.meshcore_admin_console_needs_admin
import org.meshtastic.core.resources.meshcore_admin_send

@Composable
internal fun ConsoleCard(session: RepeaterSession, onSend: (String) -> Unit) {
    var command by rememberSaveable { mutableStateOf("") }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    // Read-only commands go at once; anything else waits for the confirm dialog.
    val submit: (String) -> Unit = { text ->
        if (cliRisk(text) == CliRisk.READ_ONLY) onSend(text.trim()) else pending = text.trim()
    }
    AdminCard {
        Text(text = stringResource(Res.string.meshcore_admin_console), style = MaterialTheme.typography.titleMedium)
        if (!session.isAdmin) {
            Note(stringResource(Res.string.meshcore_admin_console_needs_admin))
            return@AdminCard
        }
        RouteLine(session)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUICK_CLI_COMMANDS.forEach { quick -> AssistChip(onClick = { onSend(quick) }, label = { Text(quick) }) }
        }
        val bytes = command.trim().encodeToByteArray().size
        val tooLong = bytes > MESHCORE_MAX_CLI_BYTES
        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.meshcore_admin_command)) },
            supportingText = {
                Text(stringResource(Res.string.meshcore_admin_command_bytes, bytes, MESHCORE_MAX_CLI_BYTES))
            },
            isError = tooLong,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
        )
        Button(
            onClick = {
                submit(command)
                command = ""
            },
            enabled = command.isNotBlank() && !tooLong,
        ) {
            Text(stringResource(Res.string.meshcore_admin_send))
        }
        Note(stringResource(Res.string.meshcore_admin_console_hint))
        ConsoleLog(session.console)
    }
    pending?.let { text ->
        ConfirmCommandDialog(
            command = text,
            risk = cliRisk(text),
            onConfirm = {
                pending = null
                onSend(text)
            },
            onDismiss = { pending = null },
        )
    }
}

/** Newest first, so an answer shows up next to the box it was typed in. */
@Composable
private fun ConsoleLog(lines: List<ConsoleLine>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.asReversed().forEach { line ->
            Column {
                Text(
                    text = DateFormatter.formatTimeWithSeconds(line.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(
                        text = if (line.outgoing) "> ${line.text}" else line.text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (line.outgoing) FontWeight.Bold else FontWeight.Normal,
                        color =
                        if (line.outgoing) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmCommandDialog(command: String, risk: CliRisk, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val lockout = risk == CliRisk.LOCKOUT
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.meshcore_admin_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.meshcore_admin_confirm_text))
                Text(text = command, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                if (lockout) {
                    Text(
                        text = stringResource(Res.string.meshcore_admin_confirm_lockout),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors =
                if (lockout) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(stringResource(Res.string.meshcore_admin_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
