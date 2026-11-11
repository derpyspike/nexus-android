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
package org.meshtastic.feature.node.jencore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_contact_unverified
import org.meshtastic.core.resources.jencore_last_heard
import org.meshtastic.core.resources.jencore_no_contacts
import org.meshtastic.core.resources.jencore_node_type
import org.meshtastic.core.resources.jencore_path_label
import org.meshtastic.core.resources.jencore_public_key
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr

@Composable
internal fun RawContactsTab(contacts: List<RawTunnelContact>) {
    if (contacts.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(Res.string.jencore_no_contacts),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(contacts, key = { it.publicKey.hex() }) { contact ->
            ContactCard(contact)
        }
    }
}

@Composable
private fun ContactCard(contact: RawTunnelContact) {
    val details = buildList {
        add(stringResource(Res.string.jencore_node_type) + " " + meshCoreNodeTypeName(contact.nodeType))
        add(stringResource(Res.string.jencore_last_heard) + " " + DateFormatter.formatDateTime(contact.lastHeard))
        if (contact.pathHashes.isNotEmpty()) {
            add(stringResource(Res.string.jencore_path_label) + " " + contact.pathHashes.joinToString("") { it.hex() })
        }
    }
    val metrics = buildList {
        contact.rssi?.let { add("${stringResource(Res.string.rssi)} ${MetricFormatter.rssi(it)}") }
        contact.snr?.let { add("${stringResource(Res.string.snr)} ${MetricFormatter.snr(it)}") }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = contact.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            if (metrics.isNotEmpty()) {
                Text(
                    text = metrics.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(Res.string.jencore_public_key),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SelectionContainer {
                Text(
                    text = contact.publicKey.hex(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Text(
                text = stringResource(Res.string.jencore_contact_unverified),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
