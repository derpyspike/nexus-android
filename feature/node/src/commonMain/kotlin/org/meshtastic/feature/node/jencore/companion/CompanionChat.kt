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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import okio.ByteString.Companion.decodeHex
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.CompanionChannel
import org.meshtastic.core.model.CompanionContact
import org.meshtastic.core.model.CompanionConversation
import org.meshtastic.core.model.MESHCORE_MAX_TEXT_BYTES
import org.meshtastic.core.model.MeshCoreNodeType
import org.meshtastic.core.model.meshCoreContactLink
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.repository.RoomLogin
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.back
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.companion_bytes
import org.meshtastic.core.resources.companion_clear_chat
import org.meshtastic.core.resources.companion_clear_confirm
import org.meshtastic.core.resources.companion_contact_info
import org.meshtastic.core.resources.companion_favourite
import org.meshtastic.core.resources.companion_info_manual
import org.meshtastic.core.resources.companion_info_route
import org.meshtastic.core.resources.companion_info_type
import org.meshtastic.core.resources.companion_message_hint
import org.meshtastic.core.resources.companion_remove
import org.meshtastic.core.resources.companion_remove_confirm
import org.meshtastic.core.resources.companion_reset_path
import org.meshtastic.core.resources.companion_room_no_answer
import org.meshtastic.core.resources.companion_room_password
import org.meshtastic.core.resources.companion_room_sign_in
import org.meshtastic.core.resources.companion_room_signed_in
import org.meshtastic.core.resources.companion_room_waiting
import org.meshtastic.core.resources.companion_route_direct
import org.meshtastic.core.resources.companion_route_flood
import org.meshtastic.core.resources.companion_unfavourite
import org.meshtastic.core.resources.jencore_contact_position
import org.meshtastic.core.resources.jencore_last_heard
import org.meshtastic.core.resources.jencore_path_label
import org.meshtastic.core.resources.jencore_trace
import org.meshtastic.core.resources.meshcore_admin_manage
import org.meshtastic.core.resources.send
import org.meshtastic.core.ui.component.CopyIconButton
import org.meshtastic.core.ui.icon.ArrowBack
import org.meshtastic.core.ui.icon.Info
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Send

/** One DM or channel conversation, with the room sign-in for room servers. */
@Suppress("ViewModelForwarding")
@Composable
internal fun CompanionChatPage(
    viewModel: CompanionViewModel,
    conversation: String,
    onManage: ((String) -> Unit)? = {},
    onTrace: ((String) -> Unit)? = {},
    onBack: () -> Unit = { viewModel.openConversation(null) },
) {
    var showInfo by rememberSaveable(conversation) { mutableStateOf(false) }
    val data by viewModel.data.collectAsStateWithLifecycle()
    val rooms by viewModel.rooms.collectAsStateWithLifecycle()
    val names by viewModel.hashNames.collectAsStateWithLifecycle()
    val regions by viewModel.regionNames.collectAsStateWithLifecycle()
    val contactKey = CompanionConversation.contactKey(conversation)
    val channelKey = CompanionConversation.channelKey(conversation)
    val contact = contactKey?.let { key -> data.contacts.firstOrNull { it.publicKeyHex == key } }
    val channel = channelKey?.let { key -> data.channels.firstOrNull { it.keyHex == key } }
    val messages = remember(data.messages, conversation) { data.messages.filter { it.conversation == conversation } }
    val starts = remember(messages) { runStarts(messages) }
    val back = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(state = back, isBackEnabled = true, onBackCompleted = onBack)
    LaunchedEffect(messages.size) { viewModel.markRead(conversation) }

    Column(modifier = Modifier.fillMaxSize()) {
        ChatHeader(
            title = contact?.name ?: channel?.name ?: conversation,
            subtitle = contact?.let { routeText(it) },
            onBack = onBack,
            onInfo = contact?.let { { showInfo = !showInfo } },
        )
        ConversationRegion(contact, channel, data.profile.regionScope, regions, viewModel)
        if (contact != null && showInfo) {
            ContactInfoCard(contact = contact, onManage = onManage, onTrace = onTrace)
        }
        if (contact != null) {
            ContactActions(contact = contact, conversation = conversation, viewModel = viewModel)
            if (contact.nodeType == MeshCoreNodeType.ROOM) {
                RoomSignIn(
                    state = rooms[contact.publicKeyHex],
                    onSignIn = { viewModel.loginRoom(contact.publicKeyHex, it) },
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items(messages.indices.reversed().toList(), key = { messages[it].id }) { index ->
                val message = messages[index]
                MessageBubble(
                    message = message,
                    names = names,
                    startsRun = starts[index],
                    onResend = contactKey?.let { key -> { viewModel.sendText(key, message.text) } },
                )
            }
        }
        ChatInput(
            onSend = { text ->
                when {
                    contactKey != null -> viewModel.sendText(contactKey, text)
                    channelKey != null -> viewModel.sendChannel(channelKey, text)
                }
            },
        )
    }
}

/** The region this chat's floods go to: the contact's or channel's own, or the default. */
@Suppress("ViewModelForwarding")
@Composable
private fun ConversationRegion(
    contact: CompanionContact?,
    channel: CompanionChannel?,
    defaultRegion: String?,
    regions: List<String>,
    viewModel: CompanionViewModel,
) {
    val scoped = contact?.let { it.name to it.regionScope } ?: channel?.let { it.name to it.regionScope }
    scoped?.let { (name, scope) ->
        RegionButton(
            title = name,
            scope = scope,
            defaultRegion = defaultRegion,
            regions = regions,
            onPick = { region ->
                when {
                    contact != null -> viewModel.setContactRegion(contact.publicKeyHex, region)
                    channel != null -> viewModel.setChannelRegion(channel.keyHex, region)
                }
            },
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun routeText(contact: CompanionContact): String = contact.hops?.let {
    stringResource(Res.string.companion_route_direct, it)
} ?: stringResource(Res.string.companion_route_flood)

@Composable
private fun ChatHeader(title: String, subtitle: String?, onBack: () -> Unit, onInfo: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
        IconButton(onClick = onBack) {
            Icon(MeshtasticIcons.ArrowBack, contentDescription = stringResource(Res.string.back))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        onInfo?.let { toggle ->
            IconButton(onClick = toggle) {
                Icon(MeshtasticIcons.Info, contentDescription = stringResource(Res.string.companion_contact_info))
            }
        }
    }
}

/** Favourite, route reset, share link, clear and remove, each a small button; the last two are confirmed. */
@Composable
private fun ContactActions(contact: CompanionContact, conversation: String, viewModel: CompanionViewModel) {
    var confirm by remember { mutableStateOf<Boolean?>(null) }
    val link =
        remember(contact) { meshCoreContactLink(contact.name, contact.publicKeyHex.decodeHex(), contact.nodeType) }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        TextButton(onClick = { viewModel.setFavourite(contact.publicKeyHex, !contact.favourite) }) {
            Text(
                stringResource(
                    if (contact.favourite) Res.string.companion_unfavourite else Res.string.companion_favourite,
                ),
            )
        }
        if (contact.outPathLength != null) {
            TextButton(onClick = { viewModel.resetPath(contact.publicKeyHex) }) {
                Text(stringResource(Res.string.companion_reset_path))
            }
        }
        CopyIconButton(valueToCopy = link)
        TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.companion_clear_chat)) }
        TextButton(onClick = { confirm = true }) {
            Text(stringResource(Res.string.companion_remove), color = MaterialTheme.colorScheme.error)
        }
    }
    val removing = confirm ?: return
    AlertDialog(
        onDismissRequest = { confirm = null },
        text = {
            Text(
                if (removing) {
                    stringResource(Res.string.companion_remove_confirm, contact.name)
                } else {
                    stringResource(Res.string.companion_clear_confirm)
                },
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.clearConversation(conversation)
                    if (removing) {
                        viewModel.removeContact(contact.publicKeyHex)
                        viewModel.openConversation(null)
                    }
                    confirm = null
                },
            ) {
                Text(
                    stringResource(if (removing) Res.string.companion_remove else Res.string.companion_clear_chat),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun RoomSignIn(state: RoomLogin?, onSignIn: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it.take(PASSWORD_MAX) },
                label = { Text(stringResource(Res.string.companion_room_password)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { onSignIn(password) }, enabled = state != RoomLogin.WAITING) {
                Text(stringResource(Res.string.companion_room_sign_in))
            }
        }
        val status =
            when (state) {
                RoomLogin.WAITING -> stringResource(Res.string.companion_room_waiting)
                RoomLogin.SIGNED_IN -> stringResource(Res.string.companion_room_signed_in)
                RoomLogin.NO_ANSWER -> stringResource(Res.string.companion_room_no_answer)
                null -> null
            }
        status?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = if (state == RoomLogin.NO_ANSWER) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        }
    }
}

private const val PASSWORD_MAX = 15

@Composable
private fun ChatInput(onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val bytes = text.encodeToByteArray().size
    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { typed -> if (typed.encodeToByteArray().size <= MESHCORE_MAX_TEXT_BYTES) text = typed },
            placeholder = { Text(stringResource(Res.string.companion_message_hint)) },
            supportingText = { Text(stringResource(Res.string.companion_bytes, bytes, MESHCORE_MAX_TEXT_BYTES)) },
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = {
                onSend(text)
                text = ""
            },
            enabled = text.isNotBlank(),
        ) {
            Icon(MeshtasticIcons.Send, contentDescription = stringResource(Res.string.send))
        }
    }
}

/** Who the contact is: key, type, route, when it was last heard and where it said it is, with its tools. */
@Composable
private fun ContactInfoCard(contact: CompanionContact, onManage: ((String) -> Unit)?, onTrace: ((String) -> Unit)?) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            InfoLine(stringResource(Res.string.companion_info_type), meshCoreNodeTypeName(contact.nodeType))
            InfoLine(stringResource(Res.string.companion_info_route), routeText(contact))
            contact.outPathHex
                ?.takeIf { it.isNotEmpty() }
                ?.let { InfoLine(stringResource(Res.string.jencore_path_label), it) }
            InfoLine(
                stringResource(Res.string.jencore_last_heard),
                if (contact.lastHeard > 0) DateFormatter.formatDateTime(contact.lastHeard) else "–",
            )
            contact.latitudeI?.let { lat ->
                contact.longitudeI?.let { lon ->
                    InfoLine(
                        stringResource(Res.string.jencore_contact_position),
                        listOf(lat, lon).joinToString(", ") {
                            NumberFormatter.format(it / MICRODEGREES, POSITION_DECIMALS)
                        },
                    )
                }
            }
            if (contact.manual) {
                Text(stringResource(Res.string.companion_info_manual), style = MaterialTheme.typography.labelSmall)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    contact.publicKeyHex,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
                CopyIconButton(valueToCopy = contact.publicKeyHex)
            }
            val infrastructure =
                contact.nodeType == MeshCoreNodeType.REPEATER || contact.nodeType == MeshCoreNodeType.ROOM
            if (infrastructure && onManage != null && onTrace != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onManage(contact.publicKeyHex) }) {
                        Text(stringResource(Res.string.meshcore_admin_manage))
                    }
                    OutlinedButton(onClick = { onTrace(contact.publicKeyHex) }) {
                        Text(stringResource(Res.string.jencore_trace))
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, modifier = Modifier.weight(INFO_LABEL_WEIGHT), style = MaterialTheme.typography.labelMedium)
        Text(value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
    }
}

private const val MICRODEGREES = 1_000_000.0
private const val POSITION_DECIMALS = 5
private const val INFO_LABEL_WEIGHT = 0.4f
