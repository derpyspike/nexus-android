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
@file:Suppress("TooManyFunctions")

package org.meshtastic.feature.node.jencore.companion

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import okio.ByteString.Companion.decodeHex
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.model.CompanionConversation
import org.meshtastic.core.model.CompanionData
import org.meshtastic.core.model.CompanionProfile
import org.meshtastic.core.model.MESHCORE_MAX_NAME_BYTES
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.meshCoreChannelLink
import org.meshtastic.core.model.meshCoreContactLink
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.companion_add_channel
import org.meshtastic.core.resources.companion_add_link
import org.meshtastic.core.resources.companion_advert_flood
import org.meshtastic.core.resources.companion_advert_zero_hop
import org.meshtastic.core.resources.companion_auto_add
import org.meshtastic.core.resources.companion_channel_key
import org.meshtastic.core.resources.companion_channel_name
import org.meshtastic.core.resources.companion_channels
import org.meshtastic.core.resources.companion_chats
import org.meshtastic.core.resources.companion_contacts
import org.meshtastic.core.resources.companion_link_hint
import org.meshtastic.core.resources.companion_me
import org.meshtastic.core.resources.companion_name
import org.meshtastic.core.resources.companion_name_hint
import org.meshtastic.core.resources.companion_need_name_card
import org.meshtastic.core.resources.companion_no_chats
import org.meshtastic.core.resources.companion_offline_note
import org.meshtastic.core.resources.companion_public_key
import org.meshtastic.core.resources.companion_remove
import org.meshtastic.core.resources.companion_scan
import org.meshtastic.core.resources.companion_share_link
import org.meshtastic.core.resources.companion_share_location
import org.meshtastic.core.resources.companion_your_link
import org.meshtastic.core.resources.save
import org.meshtastic.core.ui.component.CopyIconButton
import org.meshtastic.core.ui.util.LocalBarcodeScannerProvider
import org.meshtastic.core.ui.util.LocalBarcodeScannerSupported
import org.meshtastic.core.ui.util.rememberQrCodePainter

private const val CHATS = 0
private const val CHANNELS = 1
private const val CONTACTS = 2
private const val ME = 3
private const val QR_SIZE = 220
private const val KEY_PREFIX_CHARS = 8

/**
 * The virtual companion: chats, channels, contacts and the "me" card, or one conversation when it is open. [contacts]
 * draws the heard-contacts page with a Message action, so the discovery tools stay where they were.
 */
@Suppress("ViewModelForwarding")
@Composable
internal fun CompanionTab(
    viewModel: CompanionViewModel,
    onManage: (String) -> Unit = {},
    onTrace: (String) -> Unit = {},
    contacts: @Composable (onMessage: (RawTunnelContact) -> Unit) -> Unit,
) {
    val data by viewModel.data.collectAsStateWithLifecycle()
    val open by viewModel.open.collectAsStateWithLifecycle()
    val conversation = open
    if (conversation != null) {
        CompanionChatPage(viewModel = viewModel, conversation = conversation, onManage = onManage, onTrace = onTrace)
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(CHATS) }
    Column(modifier = Modifier.fillMaxSize()) {
        CompanionTabs(tab = tab, unread = totalUnread(data), onSelect = { tab = it })
        when (tab) {
            CHATS -> {
                if (data.profile.name.isBlank()) NameNeededCard(onOpenMe = { tab = ME })
                ChatList(data = data, onOpen = viewModel::openConversation)
            }

            CHANNELS -> ChannelList(data = data, viewModel = viewModel)

            CONTACTS -> contacts(viewModel::message)

            else -> MeCard(viewModel = viewModel)
        }
    }
}

internal fun totalUnread(data: CompanionData): Int =
    data.messages.map { it.conversation }.distinct().sumOf { data.unread(it) }

@Composable
private fun CompanionTabs(tab: Int, unread: Int, onSelect: (Int) -> Unit) {
    val titles =
        listOf(
            Res.string.companion_chats,
            Res.string.companion_channels,
            Res.string.companion_contacts,
            Res.string.companion_me,
        )
    SecondaryTabRow(selectedTabIndex = tab) {
        titles.forEachIndexed { index, title ->
            Tab(
                selected = tab == index,
                onClick = { onSelect(index) },
                text = {
                    if (index == CHATS && unread > 0) {
                        BadgedBox(badge = { Badge { Text("$unread") } }) { Text(stringResource(title)) }
                    } else {
                        Text(stringResource(title))
                    }
                },
            )
        }
    }
}

/** One line per conversation, newest first, favourites on top. */
@Composable
private fun ChatList(data: CompanionData, onOpen: (String) -> Unit) {
    val rows = remember(data) { chatRows(data) }
    if (rows.isEmpty()) {
        Text(
            text = stringResource(Res.string.companion_no_chats),
            modifier = Modifier.padding(24.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(rows, key = { it.conversation }) { row -> ChatRow(row = row, onClick = { onOpen(row.conversation) }) }
    }
}

internal data class ChatRowData(
    val conversation: String,
    val title: String,
    val preview: String,
    val at: Long,
    val unread: Int,
    val favourite: Boolean,
    val channel: Boolean,
)

internal fun chatRows(data: CompanionData): List<ChatRowData> = data.messages
    .groupBy { it.conversation }
    .map { (conversation, messages) ->
        val last = messages.maxBy { it.at }
        val contactKey = CompanionConversation.contactKey(conversation)
        val contact = contactKey?.let { key -> data.contacts.firstOrNull { it.publicKeyHex == key } }
        val channel =
            CompanionConversation.channelKey(conversation)?.let { key ->
                data.channels.firstOrNull { it.keyHex == key }
            }
        ChatRowData(
            conversation = conversation,
            title = contact?.name ?: channel?.name ?: contactKey?.take(KEY_PREFIX_CHARS) ?: conversation,
            preview = listOfNotNull(last.sender?.takeIf { channel != null }, last.text).joinToString(": "),
            at = last.at,
            unread = data.unread(conversation),
            favourite = contact?.favourite == true,
            channel = channel != null,
        )
    }
    .sortedWith(compareByDescending<ChatRowData> { it.favourite }.thenByDescending { it.at })

/** [chatRows], then the joined channels nobody has written in yet, by name; those rows carry no time. */
internal fun chatAndChannelRows(data: CompanionData): List<ChatRowData> {
    val chats = chatRows(data)
    val listed = chats.map { it.conversation }.toSet()
    val quiet =
        data.channels
            .map { it to CompanionConversation.channel(it.keyHex) }
            .filter { (_, conversation) -> conversation !in listed }
            .map { (channel, conversation) ->
                ChatRowData(
                    conversation = conversation,
                    title = channel.name,
                    preview = "",
                    at = 0,
                    unread = 0,
                    favourite = false,
                    channel = true,
                )
            }
            .sortedBy { it.title.lowercase() }
    return chats + quiet
}

@Composable
internal fun ChatRow(row: ChatRowData, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = (if (row.favourite) "★ " else "") + row.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (row.unread > 0) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = row.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (row.at > 0) {
                    Text(text = DateFormatter.formatRelativeTime(row.at), style = MaterialTheme.typography.labelSmall)
                }
                if (row.unread > 0) Badge { Text("${row.unread}") }
            }
        }
    }
}

/** Joined channels with their share links, and the join/create form. */
@Composable
private fun ChannelList(data: CompanionData, viewModel: CompanionViewModel) {
    var adding by remember { mutableStateOf(false) }
    if (adding) {
        AddChannelDialog(
            onAdd = { name, key ->
                viewModel.addChannel(name, key)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                OutlinedButton(onClick = { adding = true }) { Text(stringResource(Res.string.companion_add_channel)) }
                AddLinkButton(onAdd = viewModel::addFromLink)
                ScanLinkButton(onAdd = viewModel::addFromLink)
            }
        }
        items(data.channels, key = { it.keyHex }) { channel ->
            val regions by viewModel.regionNames.collectAsStateWithLifecycle()
            val conversation = CompanionConversation.channel(channel.keyHex)
            val link = remember(channel) { meshCoreChannelLink(channel.name, channel.keyHex.decodeHex()) }
            Card(
                modifier = Modifier.fillMaxWidth().clickable { viewModel.openConversation(conversation) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(modifier = Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = channel.name, style = MaterialTheme.typography.titleMedium)
                        val unread = data.unread(conversation)
                        if (unread > 0) Badge { Text("$unread") }
                        ChannelRegionButton(
                            channel = channel,
                            defaultRegion = data.profile.regionScope,
                            regions = regions,
                            onPick = { viewModel.setChannelRegion(channel.keyHex, it) },
                        )
                    }
                    CopyIconButton(valueToCopy = link)
                    TextButton(onClick = { viewModel.removeChannel(channel.keyHex) }) {
                        Text(stringResource(Res.string.companion_remove))
                    }
                }
            }
        }
    }
}

@Composable
private fun AddChannelDialog(onAdd: (String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("#") }
    var key by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.companion_add_channel)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.companion_channel_name)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it.filter { c -> c.isLetterOrDigit() } },
                    label = { Text(stringResource(Res.string.companion_channel_key)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name, key) }, enabled = name.isNotBlank() && name != "#") {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** A button that asks for a `meshcore://` link and adds the contact or channel in it. */
@Composable
internal fun AddLinkButton(onAdd: (String) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    OutlinedButton(onClick = { asking = true }) { Text(stringResource(Res.string.companion_add_link)) }
    if (!asking) return
    AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(Res.string.companion_add_link)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(Res.string.companion_link_hint)) },
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onAdd(text)
                    text = ""
                    asking = false
                },
                enabled = text.isNotBlank(),
            ) {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** Name, location and auto-add settings, the adverts, and our own contact link with its QR code. */
@Composable
private fun MeCard(viewModel: CompanionViewModel) {
    val data by viewModel.data.collectAsStateWithLifecycle()
    val keyHex by viewModel.publicKeyHex.collectAsStateWithLifecycle()
    val profile = data.profile
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(Res.string.companion_offline_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NameField(profile = profile, onSave = viewModel::setProfile)
        SwitchRow(Res.string.companion_share_location, profile.shareLocation) {
            viewModel.setProfile(profile.copy(shareLocation = it))
        }
        SwitchRow(Res.string.companion_auto_add, profile.autoAdd) { viewModel.setProfile(profile.copy(autoAdd = it)) }
        HashSizeRow(size = profile.pathHashSize) { viewModel.setProfile(profile.copy(pathHashSize = it)) }
        val regions by viewModel.regionNames.collectAsStateWithLifecycle()
        RegionChoice(
            current = profile.regionScope,
            regions = regions,
            onPick = {
                viewModel.setProfile(profile.copy(regionScope = it))
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.sendAdvert(flood = false) }, enabled = profile.name.isNotBlank()) {
                Text(stringResource(Res.string.companion_advert_zero_hop))
            }
            OutlinedButton(onClick = { viewModel.sendAdvert(flood = true) }, enabled = profile.name.isNotBlank()) {
                Text(stringResource(Res.string.companion_advert_flood))
            }
        }
        keyHex?.let { key -> OwnLink(name = profile.name, keyHex = key) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddLinkButton(onAdd = viewModel::addFromLink)
            ScanLinkButton(onAdd = viewModel::addFromLink)
        }
    }
}

@Composable
private fun NameField(profile: CompanionProfile, onSave: (CompanionProfile) -> Unit) {
    var name by remember(profile.name) { mutableStateOf(profile.name) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { typed -> if (typed.encodeToByteArray().size <= MESHCORE_MAX_NAME_BYTES) name = typed },
            label = { Text(stringResource(Res.string.companion_name)) },
            supportingText = { Text(stringResource(Res.string.companion_name_hint)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onSave(profile.copy(name = name.trim())) }, enabled = name.trim() != profile.name) {
            Text(stringResource(Res.string.save))
        }
    }
}

@Composable
private fun SwitchRow(label: StringResource, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ColumnScope.OwnLink(name: String, keyHex: String) {
    val link =
        remember(name, keyHex) {
            meshCoreContactLink(name.ifBlank { keyHex.take(KEY_PREFIX_CHARS) }, keyHex.decodeHex())
        }
    Text(text = stringResource(Res.string.companion_public_key), style = MaterialTheme.typography.labelMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(modifier = Modifier.weight(1f)) {
            Text(text = keyHex, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
        }
        CopyIconButton(valueToCopy = keyHex)
    }
    Text(text = stringResource(Res.string.companion_your_link), style = MaterialTheme.typography.labelMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.companion_share_link),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
        )
        CopyIconButton(valueToCopy = link)
    }
    Image(
        painter = rememberQrCodePainter(link),
        contentDescription = stringResource(Res.string.companion_your_link),
        modifier = Modifier.size(QR_SIZE.dp).align(Alignment.CenterHorizontally),
    )
}

/** Shown until a name is typed: without one no advert goes out and channel messages are refused. */
@Composable
private fun NameNeededCard(onOpenMe: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(Res.string.companion_need_name_card),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onOpenMe) { Text(stringResource(Res.string.companion_me)) }
        }
    }
}

/** Scans a contact or channel QR code with the platform scanner; nothing is drawn where scanning is not available. */
@Composable
internal fun ScanLinkButton(onAdd: (String) -> Unit) {
    if (!LocalBarcodeScannerSupported.current) return
    val scanner = LocalBarcodeScannerProvider.current { result -> result?.let(onAdd) }
    OutlinedButton(onClick = scanner::startScan) { Text(stringResource(Res.string.companion_scan)) }
}
