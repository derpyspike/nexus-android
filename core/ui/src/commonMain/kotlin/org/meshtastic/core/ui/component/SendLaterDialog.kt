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
package org.meshtastic.core.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.nowInstant
import org.meshtastic.core.common.util.systemTimeZone
import org.meshtastic.core.model.schedule.dueAtClockTime
import org.meshtastic.core.model.schedule.dueAtInMinutes
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.send_later
import org.meshtastic.core.resources.send_later_at_time
import org.meshtastic.core.resources.send_later_confirm
import org.meshtastic.core.resources.send_later_in_minutes
import org.meshtastic.core.resources.send_later_minutes_value
import org.meshtastic.core.resources.send_later_note
import org.meshtastic.core.resources.send_later_time_value
import org.meshtastic.core.resources.send_later_when

/**
 * Asks when to send [text]: so many minutes from now, or the next time the phone's clock shows a given time. [onPick]
 * gets the moment in epoch milliseconds.
 */
@Composable
fun SendLaterDialog(text: String, onPick: (dueAt: Long) -> Unit, onDismiss: () -> Unit) {
    var byClock by rememberSaveable { mutableStateOf(false) }
    var value by rememberSaveable { mutableStateOf("") }
    val dueAt = if (byClock) dueAtClockTime(value, nowInstant, systemTimeZone) else dueAtInMinutes(value, nowInstant)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.send_later)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !byClock,
                        onClick = {
                            byClock = false
                            value = ""
                        },
                        label = { Text(stringResource(Res.string.send_later_in_minutes)) },
                    )
                    FilterChip(
                        selected = byClock,
                        onClick = {
                            byClock = true
                            value = ""
                        },
                        label = { Text(stringResource(Res.string.send_later_at_time)) },
                    )
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = {
                        Text(
                            stringResource(
                                if (byClock) Res.string.send_later_time_value else Res.string.send_later_minutes_value,
                            ),
                        )
                    },
                    supportingText = {
                        dueAt?.let {
                            Text(stringResource(Res.string.send_later_when, DateFormatter.formatDateTime(it)))
                        }
                    },
                    isError = value.isNotBlank() && dueAt == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(Res.string.send_later_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { dueAt?.let(onPick) }, enabled = dueAt != null) {
                Text(stringResource(Res.string.send_later_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
