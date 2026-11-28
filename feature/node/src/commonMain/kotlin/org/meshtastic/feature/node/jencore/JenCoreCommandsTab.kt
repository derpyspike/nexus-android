/*
 * Copyright (c) 2026 Meshtastic LLC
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
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.Node
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_commands
import org.meshtastic.core.resources.jencore_contacts_empty
import org.meshtastic.core.resources.jencore_known_contacts
import org.meshtastic.core.resources.jencore_local_hint
import org.meshtastic.core.resources.jencore_manual_hash
import org.meshtastic.core.resources.jencore_ping
import org.meshtastic.core.resources.jencore_ping_hint
import org.meshtastic.core.resources.jencore_replies_hint
import org.meshtastic.core.resources.jencore_trace
import org.meshtastic.core.resources.jencore_trace_bytes
import org.meshtastic.core.resources.jencore_trace_invalid
import org.meshtastic.core.resources.jencore_trace_ping
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.JENCORE_TRACE_HASH_SIZES
import org.meshtastic.feature.node.model.JenCoreCommand
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.jenCoreHexOrNull
import org.meshtastic.feature.node.model.jenCorePingTargetOrNull
import org.meshtastic.feature.node.model.jenCoreTracePathOrNull

@Composable
internal fun CommandsTab(
    contacts: List<Node>,
    exchanges: List<NexusExchange>,
    onCommand: (JenCoreCommand) -> Unit,
    onTrace: (Int, String) -> Unit,
    onPing: (String, Int) -> Unit,
) {
    var hashSize by rememberSaveable { mutableIntStateOf(JENCORE_TRACE_HASH_SIZES.last()) }
    var target by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = stringResource(Res.string.jencore_local_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { CommandCard(onCommand = onCommand) }
        item {
            TracePingCard(
                contacts = contacts,
                hashSize = hashSize,
                onHashSizeChange = { hashSize = it },
                target = target,
                onTargetChange = { target = it },
                onTrace = { onTrace(hashSize, target) },
                onPing = { onPing(target, hashSize) },
            )
        }
        item {
            Text(
                text = stringResource(Res.string.jencore_replies_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (exchanges.isNotEmpty()) item { NexusRepliesSection(exchanges) }
    }
}

@Suppress("LongMethod")
@Composable
private fun TracePingCard(
    contacts: List<Node>,
    hashSize: Int,
    onHashSizeChange: (Int) -> Unit,
    target: String,
    onTargetChange: (String) -> Unit,
    onTrace: () -> Unit,
    onPing: () -> Unit,
) {
    var showContacts by remember { mutableStateOf(false) }
    // Same validators the ViewModel sends with, so the buttons can never be enabled for text that would not be sent.
    val trimmedTarget = target.trim()
    val isNeighborTarget = jenCoreHexOrNull(target) == null && jenCorePingTargetOrNull(target) != null
    val isTraceTargetValid = jenCoreTracePathOrNull(target, hashSize) != null
    val isPingTargetValid = jenCorePingTargetOrNull(target) != null
    val supportingText =
        when {
            trimmedTarget.isEmpty() -> null
            isNeighborTarget -> Res.string.jencore_ping_hint
            isTraceTargetValid -> null
            else -> Res.string.jencore_trace_invalid
        }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = stringResource(Res.string.jencore_trace_ping), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                JENCORE_TRACE_HASH_SIZES.forEach { size ->
                    FilterChip(
                        selected = hashSize == size,
                        onClick = { onHashSizeChange(size) },
                        label = { Text(stringResource(Res.string.jencore_trace_bytes, size)) },
                    )
                }
            }
            OutlinedTextField(
                value = target,
                onValueChange = onTargetChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.jencore_manual_hash)) },
                supportingText = supportingText?.let { text -> { Text(stringResource(text)) } },
                singleLine = true,
            )
            Box {
                TextButton(onClick = { showContacts = true }) {
                    Text(stringResource(Res.string.jencore_known_contacts))
                }
                DropdownMenu(expanded = showContacts, onDismissRequest = { showContacts = false }) {
                    if (contacts.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.jencore_contacts_empty)) },
                            onClick = { showContacts = false },
                        )
                    } else {
                        contacts.forEach { node ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = contactLabel(node),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                onClick = {
                                    onTargetChange(hashPrefix(node, hashSize))
                                    showContacts = false
                                },
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onTrace, enabled = isTraceTargetValid) {
                    Text(stringResource(Res.string.jencore_trace))
                }
                OutlinedButton(onClick = onPing, enabled = isPingTargetValid) {
                    Text(stringResource(Res.string.jencore_ping))
                }
            }
        }
    }
}

@Composable
private fun CommandCard(onCommand: (JenCoreCommand) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = stringResource(Res.string.jencore_commands), style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                JenCoreCommand.entries.forEach { command ->
                    OutlinedButton(onClick = { onCommand(command) }) {
                        Text(stringResource(command.labelRes))
                    }
                }
            }
        }
    }
}

private fun contactLabel(node: Node): String =
    node.user.long_name.ifBlank { node.user.short_name.ifBlank { node.user.id } }

private fun hashPrefix(node: Node, size: Int): String {
    val key = node.publicKey ?: node.user.public_key
    return key.substring(0, size.coerceAtMost(key.size)).hex()
}
