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

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.clear
import org.meshtastic.core.resources.jencore_contacts_all
import org.meshtastic.core.resources.jencore_contacts_direct_only
import org.meshtastic.core.resources.jencore_contacts_group
import org.meshtastic.core.resources.jencore_contacts_no_match
import org.meshtastic.core.resources.jencore_contacts_search
import org.meshtastic.core.resources.jencore_contacts_shown
import org.meshtastic.core.resources.jencore_contacts_sort
import org.meshtastic.core.resources.jencore_contacts_sort_name
import org.meshtastic.core.resources.jencore_contacts_sort_signal
import org.meshtastic.core.resources.jencore_last_heard
import org.meshtastic.core.resources.jencore_no_contacts
import org.meshtastic.core.ui.icon.Close
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Search
import org.meshtastic.core.ui.icon.Sort

@Composable
internal fun RawContactsTab(
    contacts: List<RawTunnelContact>,
    onManage: ((RawTunnelContact) -> Unit)? = null,
    onTrace: ((RawTunnelContact) -> Unit)? = null,
    onMessage: ((RawTunnelContact) -> Unit)? = null,
) {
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
    var text by rememberSaveable { mutableStateOf("") }
    var filterByType by rememberSaveable { mutableStateOf(false) }
    var nodeType by rememberSaveable { mutableStateOf<Int?>(null) }
    var directOnly by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(ContactSort.LAST_HEARD) }
    var expanded by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }

    val query = ContactQuery(text, nodeType, filterByType, directOnly, sort)
    val groups = remember(contacts, query) { contacts.groupedBy(query) }
    val typeCounts = remember(contacts) { contacts.typeCounts() }
    val shown = groups.sumOf { it.contacts.size }

    Column(modifier = Modifier.fillMaxSize()) {
        ContactSearchField(text = text, onText = { text = it })
        ContactFilterRow(
            total = contacts.size,
            typeCounts = typeCounts,
            query = query,
            onAllTypes = { filterByType = false },
            onType = { type ->
                filterByType = true
                nodeType = type
            },
            onToggleDirect = { directOnly = !directOnly },
            onSort = { sort = it },
        )
        Text(
            text = stringResource(Res.string.jencore_contacts_shown, shown, contacts.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (shown == 0) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(Res.string.jencore_contacts_no_match),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        ContactGroupList(
            groups = groups,
            expanded = expanded,
            onToggle = { key -> expanded = if (key in expanded) expanded - key else expanded + key },
            onManage = onManage,
            onTrace = onTrace,
            onMessage = onMessage,
        )
    }
}

@Composable
private fun ContactGroupList(
    groups: List<ContactGroup>,
    expanded: Set<String>,
    onToggle: (String) -> Unit,
    onManage: ((RawTunnelContact) -> Unit)?,
    onTrace: ((RawTunnelContact) -> Unit)?,
    onMessage: ((RawTunnelContact) -> Unit)?,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        groups.forEach { group ->
            item(key = "group-${group.nodeType}") {
                Text(
                    text =
                    stringResource(
                        Res.string.jencore_contacts_group,
                        meshCoreNodeTypeName(group.nodeType),
                        group.contacts.size,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                )
            }
            items(group.contacts, key = { it.publicKey.hex() }) { contact ->
                val key = contact.publicKey.hex()
                ContactRow(
                    contact = contact,
                    expanded = key in expanded,
                    onClick = { onToggle(key) },
                    onManage = onManage,
                    onTrace = onTrace,
                    onMessage = onMessage,
                )
            }
        }
    }
}

@Composable
private fun ContactSearchField(text: String, onText: (String) -> Unit) {
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        singleLine = true,
        placeholder = { Text(stringResource(Res.string.jencore_contacts_search)) },
        leadingIcon = { Icon(imageVector = MeshtasticIcons.Search, contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onText("") }) {
                    Icon(imageVector = MeshtasticIcons.Close, contentDescription = stringResource(Res.string.clear))
                }
            }
        },
    )
}

@Suppress("LongParameterList")
@Composable
private fun ContactFilterRow(
    total: Int,
    typeCounts: List<Pair<Int?, Int>>,
    query: ContactQuery,
    onAllTypes: () -> Unit,
    onType: (Int?) -> Unit,
    onToggleDirect: () -> Unit,
    onSort: (ContactSort) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SortChip(sort = query.sort, onSort = onSort)
        FilterChip(
            selected = query.directOnly,
            onClick = onToggleDirect,
            label = { Text(stringResource(Res.string.jencore_contacts_direct_only)) },
        )
        FilterChip(
            selected = !query.filterByType,
            onClick = onAllTypes,
            label = { Text(stringResource(Res.string.jencore_contacts_all, total)) },
        )
        typeCounts.forEach { (type, count) ->
            FilterChip(
                selected = query.filterByType && query.nodeType == type,
                onClick = { onType(type) },
                label = {
                    Text(stringResource(Res.string.jencore_contacts_group, meshCoreNodeTypeName(type), count))
                },
            )
        }
    }
}

@Composable
private fun sortLabel(sort: ContactSort): String = when (sort) {
    ContactSort.LAST_HEARD -> stringResource(Res.string.jencore_last_heard)
    ContactSort.NAME -> stringResource(Res.string.jencore_contacts_sort_name)
    ContactSort.SIGNAL -> stringResource(Res.string.jencore_contacts_sort_signal)
}

@Composable
private fun SortChip(sort: ContactSort, onSort: (ContactSort) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = false,
            onClick = { menuOpen = true },
            label = { Text(stringResource(Res.string.jencore_contacts_sort, sortLabel(sort))) },
            leadingIcon = {
                Icon(imageVector = MeshtasticIcons.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
            },
        )
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            ContactSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(sortLabel(option)) },
                    onClick = {
                        menuOpen = false
                        onSort(option)
                    },
                )
            }
        }
    }
}

/** Characters of the public key shown in the avatar, the same short id MeshCore clients display. */
private const val AVATAR_KEY_CHARS = 2

@Composable
@ReadOnlyComposable
private fun avatarColors(nodeType: Int?): Pair<Color, Color> = when (nodeType) {
    MESHCORE_TYPE_REPEATER ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer

    MESHCORE_TYPE_ROOM ->
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer

    MESHCORE_TYPE_CHAT -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer

    else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurface
}

@Composable
internal fun ContactAvatar(keyHex: String, nodeType: Int?, modifier: Modifier = Modifier) {
    val (background, content) = avatarColors(nodeType)
    Box(modifier = modifier.size(40.dp).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Text(
            text = keyHex.take(AVATAR_KEY_CHARS).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = content,
        )
    }
}
