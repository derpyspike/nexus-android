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

package org.meshtastic.feature.node.jencore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.jencore_known_contacts
import org.meshtastic.core.resources.jencore_manual_hash
import org.meshtastic.core.resources.jencore_trace
import org.meshtastic.core.resources.jencore_trace_bytes
import org.meshtastic.core.resources.jencore_trace_invalid
import org.meshtastic.core.resources.jencore_trace_path
import org.meshtastic.feature.node.model.JENCORE_TRACE_HASH_SIZES
import org.meshtastic.feature.node.model.jenCoreTracePathOrNull

/**
 * A trace along hashes typed by hand, sent by the app's own companion: the hash size, the path as hex, and the known
 * contacts to pick a hash from. [onTrace] gets the size and the text once it is a whole number of hashes.
 */
@Composable
internal fun ManualTraceDialog(contacts: List<TraceContact>, onTrace: (Int, String) -> Unit, onDismiss: () -> Unit) {
    var hashSize by rememberSaveable { mutableIntStateOf(JENCORE_TRACE_HASH_SIZES.last()) }
    var path by rememberSaveable { mutableStateOf("") }
    var showContacts by remember { mutableStateOf(false) }
    // The same check the trace is sent with, so the button is never enabled for text that would not be sent.
    val valid = jenCoreTracePathOrNull(path, hashSize) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.jencore_trace_path)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JENCORE_TRACE_HASH_SIZES.forEach { size ->
                        FilterChip(
                            selected = hashSize == size,
                            onClick = { hashSize = size },
                            label = { Text(stringResource(Res.string.jencore_trace_bytes, size)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.jencore_manual_hash)) },
                    isError = path.isNotBlank() && !valid,
                    supportingText =
                    if (path.isNotBlank() && !valid) {
                        { Text(stringResource(Res.string.jencore_trace_invalid)) }
                    } else {
                        null
                    },
                    singleLine = true,
                )
                TextButton(onClick = { showContacts = true }) {
                    Text(stringResource(Res.string.jencore_known_contacts))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onTrace(hashSize, path) }, enabled = valid) {
                Text(stringResource(Res.string.jencore_trace))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
    if (showContacts) {
        TraceContactPicker(
            contacts = contacts,
            hashSize = hashSize,
            onPick = { prefix ->
                path = prefix
                showContacts = false
            },
            onDismiss = { showContacts = false },
        )
    }
}
