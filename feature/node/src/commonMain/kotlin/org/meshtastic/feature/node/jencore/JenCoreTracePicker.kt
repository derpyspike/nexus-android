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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.jencore_contacts_empty
import org.meshtastic.core.resources.jencore_contacts_no_match
import org.meshtastic.core.resources.jencore_contacts_one_hop
import org.meshtastic.core.resources.jencore_contacts_search
import org.meshtastic.core.resources.jencore_hops
import org.meshtastic.core.resources.jencore_pick_contact
import org.meshtastic.core.resources.jencore_pick_contact_hint
import org.meshtastic.core.resources.jencore_route_direct
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Search

/** Lists everyone a trace or ping can target; picking one hands back its key prefix at [hashSize] bytes. */
@Composable
internal fun TraceContactPicker(
    contacts: List<TraceContact>,
    hashSize: Int,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val shown = remember(contacts, text) { contacts.matching(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.jencore_pick_contact)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (contacts.isEmpty()) {
                    Text(stringResource(Res.string.jencore_contacts_empty))
                } else {
                    Text(
                        text = stringResource(Res.string.jencore_pick_contact_hint, hashSize),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text(stringResource(Res.string.jencore_contacts_search)) },
                        leadingIcon = { Icon(imageVector = MeshtasticIcons.Search, contentDescription = null) },
                    )
                    if (shown.isEmpty()) Text(stringResource(Res.string.jencore_contacts_no_match))
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(shown, key = { it.keyHex }) { contact ->
                            TraceContactRow(
                                contact = contact,
                                hashSize = hashSize,
                                onClick = { onPick(contact.hashPrefix(hashSize)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun TraceContactRow(contact: TraceContact, hashSize: Int, onClick: () -> Unit) {
    val details =
        listOfNotNull(
            contact.nodeType?.let(::meshCoreNodeTypeName),
            contact.hops?.let { hops ->
                when (hops) {
                    0 -> stringResource(Res.string.jencore_route_direct)
                    1 -> stringResource(Res.string.jencore_contacts_one_hop)
                    else -> stringResource(Res.string.jencore_hops, hops)
                }
            },
            contact.lastHeard?.let { DateFormatter.formatRelativeTime(it) },
        )
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = contact.hashPrefix(hashSize),
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
        )
    }
}
