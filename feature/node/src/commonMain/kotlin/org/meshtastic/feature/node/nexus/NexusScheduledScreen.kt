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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.model.schedule.ScheduledSend
import org.meshtastic.core.model.schedule.ScheduledSendStatus
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.remove
import org.meshtastic.core.resources.send_later
import org.meshtastic.core.resources.send_later_clear
import org.meshtastic.core.resources.send_later_kind_command
import org.meshtastic.core.resources.send_later_kind_message
import org.meshtastic.core.resources.send_later_none
import org.meshtastic.core.resources.send_later_note
import org.meshtastic.core.resources.send_later_status_missed
import org.meshtastic.core.resources.send_later_status_pending
import org.meshtastic.core.resources.send_later_status_refused
import org.meshtastic.core.resources.send_later_status_sent

private val ScheduledSendStatus.labelRes: StringResource
    get() =
        when (this) {
            ScheduledSendStatus.PENDING -> Res.string.send_later_status_pending
            ScheduledSendStatus.SENT -> Res.string.send_later_status_sent
            ScheduledSendStatus.MISSED -> Res.string.send_later_status_missed
            ScheduledSendStatus.REFUSED -> Res.string.send_later_status_refused
        }

/**
 * Everything held for sending later, messages and Nexus commands alike: waiting ones first, then what became of the
 * rest.
 */
@Composable
fun NexusScheduledScreen(viewModel: NexusViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val items by viewModel.scheduled.collectAsStateWithLifecycle()
    NexusScaffold(
        title = stringResource(Res.string.send_later),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "note") { NexusNote(stringResource(Res.string.send_later_note)) }
            if (items.isEmpty()) item(key = "none") { NexusNote(stringResource(Res.string.send_later_none)) }
            items(items, key = { it.id }) { entry -> ScheduledCard(entry) { viewModel.removeScheduled(entry.id) } }
            if (items.any { it.status != ScheduledSendStatus.PENDING }) {
                item(key = "clear") {
                    OutlinedButton(onClick = viewModel::clearSettledScheduled) {
                        Text(stringResource(Res.string.send_later_clear))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduledCard(entry: ScheduledSend, onRemove: () -> Unit) {
    val pending = entry.status == ScheduledSendStatus.PENDING
    val failed = entry.status == ScheduledSendStatus.MISSED || entry.status == ScheduledSendStatus.REFUSED
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = DateFormatter.formatDateTime(entry.dueAt),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(entry.status.labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color =
                        if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onRemove) {
                    Text(stringResource(if (pending) Res.string.cancel else Res.string.remove))
                }
            }
            NexusNote(
                stringResource(
                    if (entry.contactKey == null) {
                        Res.string.send_later_kind_command
                    } else {
                        Res.string.send_later_kind_message
                    },
                ),
            )
            Text(text = entry.text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}
