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
package org.meshtastic.feature.node.jencore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.jencore_raw_enable_confirm
import org.meshtastic.core.resources.jencore_raw_enable_save
import org.meshtastic.core.resources.jencore_raw_enable_text
import org.meshtastic.core.resources.jencore_raw_enable_title
import org.meshtastic.core.resources.jencore_raw_mode_check
import org.meshtastic.core.resources.jencore_raw_mode_explain
import org.meshtastic.core.resources.jencore_raw_mode_off
import org.meshtastic.core.resources.jencore_raw_mode_on
import org.meshtastic.core.resources.jencore_raw_mode_title
import org.meshtastic.core.resources.jencore_raw_mode_unknown
import org.meshtastic.core.resources.jencore_raw_quiet
import org.meshtastic.core.resources.jencore_raw_quiet_never
import org.meshtastic.core.ui.util.formatAgo
import org.meshtastic.feature.node.model.NEXUS_SAVE_COMMAND
import org.meshtastic.feature.node.model.RAW_MODE_ON_COMMAND
import org.meshtastic.feature.node.model.RawMode
import org.meshtastic.feature.node.model.RawModeReading

private const val MILLIS_PER_SECOND = 1000L

/** The Commands tab's RAW card: what the radio last reported and a button to ask again. */
@Composable
internal fun RawModeCard(reading: RawModeReading?, onCheck: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.jencore_raw_mode_title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(Res.string.jencore_raw_mode_explain),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RawModeState(reading)
            OutlinedButton(onClick = onCheck) { Text(stringResource(Res.string.jencore_raw_mode_check)) }
        }
    }
}

@Composable
private fun RawModeState(reading: RawModeReading?) {
    if (reading == null) {
        Text(stringResource(Res.string.jencore_raw_mode_unknown), style = MaterialTheme.typography.bodyMedium)
        return
    }
    val ago = formatAgo((reading.time / MILLIS_PER_SECOND).toInt())
    when (reading.mode) {
        RawMode.ON ->
            Text(
                text = stringResource(Res.string.jencore_raw_mode_on, ago),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )

        RawMode.OFF ->
            Text(
                text = stringResource(Res.string.jencore_raw_mode_off, ago),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
    }
}

/** Shown above the Packets and Contacts tabs when no raw frame arrived lately: RAW may be off on the radio. */
@Composable
internal fun RawQuietNotice(lastRawFrameTime: Long?, onCheck: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                if (lastRawFrameTime == null) {
                    stringResource(Res.string.jencore_raw_quiet_never)
                } else {
                    stringResource(
                        Res.string.jencore_raw_quiet,
                        formatAgo((lastRawFrameTime / MILLIS_PER_SECOND).toInt()),
                    )
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            TextButton(onClick = onCheck) { Text(stringResource(Res.string.jencore_raw_mode_check)) }
        }
    }
}

/** The radio said RAW is off: the exact commands that would turn it on, and whether to save afterwards. */
@Composable
internal fun RawModeEnableDialog(onConfirm: (save: Boolean) -> Unit, onDismiss: () -> Unit) {
    var save by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.jencore_raw_enable_title)) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(Res.string.jencore_raw_enable_text))
                    Text(text = RAW_MODE_ON_COMMAND, fontFamily = FontFamily.Monospace)
                    if (save) Text(text = NEXUS_SAVE_COMMAND, fontFamily = FontFamily.Monospace)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = save, onCheckedChange = { save = it })
                        Text(
                            text = stringResource(Res.string.jencore_raw_enable_save),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(save) }) { Text(stringResource(Res.string.jencore_raw_enable_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
