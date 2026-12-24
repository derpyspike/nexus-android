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

package org.meshtastic.feature.node.nexus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_jc_access
import org.meshtastic.core.resources.nexus_jc_access_admin
import org.meshtastic.core.resources.nexus_jc_access_admin_text
import org.meshtastic.core.resources.nexus_jc_access_clients
import org.meshtastic.core.resources.nexus_jc_access_guest
import org.meshtastic.core.resources.nexus_jc_access_guest_open
import org.meshtastic.core.resources.nexus_jc_access_guest_text
import org.meshtastic.core.resources.nexus_jc_access_not_built
import org.meshtastic.core.resources.nexus_jc_access_readonly
import org.meshtastic.core.resources.nexus_jc_access_readonly_text
import org.meshtastic.core.resources.nexus_jc_access_text
import org.meshtastic.core.resources.nexus_jc_password_clear
import org.meshtastic.core.resources.nexus_jc_password_hint
import org.meshtastic.core.resources.nexus_jc_password_is_set
import org.meshtastic.core.resources.nexus_jc_password_new
import org.meshtastic.core.resources.nexus_jc_password_none
import org.meshtastic.core.resources.nexus_jc_password_set
import org.meshtastic.core.resources.nexus_jc_read
import org.meshtastic.core.resources.nexus_jc_room
import org.meshtastic.core.resources.nexus_jc_room_admin_password
import org.meshtastic.core.resources.nexus_jc_room_admin_password_text
import org.meshtastic.core.resources.nexus_jc_room_advert_flood
import org.meshtastic.core.resources.nexus_jc_room_advert_local
import org.meshtastic.core.resources.nexus_jc_room_default_name
import org.meshtastic.core.resources.nexus_jc_room_key
import org.meshtastic.core.resources.nexus_jc_room_kicks
import org.meshtastic.core.resources.nexus_jc_room_members
import org.meshtastic.core.resources.nexus_jc_room_name
import org.meshtastic.core.resources.nexus_jc_room_not_built
import org.meshtastic.core.resources.nexus_jc_room_on
import org.meshtastic.core.resources.nexus_jc_room_on_text
import org.meshtastic.core.resources.nexus_jc_room_open
import org.meshtastic.core.resources.nexus_jc_room_open_text
import org.meshtastic.core.resources.nexus_jc_room_open_warn
import org.meshtastic.core.resources.nexus_jc_room_password
import org.meshtastic.core.resources.nexus_jc_room_post
import org.meshtastic.core.resources.nexus_jc_room_posts
import org.meshtastic.core.resources.nexus_jc_room_reset
import org.meshtastic.core.resources.nexus_jc_room_reset_warn
import org.meshtastic.core.resources.nexus_jc_room_text
import org.meshtastic.core.resources.nexus_jc_set
import org.meshtastic.core.resources.nexus_secret_local_only
import org.meshtastic.core.resources.send
import org.meshtastic.feature.node.model.JenCoreAccessCommands
import org.meshtastic.feature.node.model.JenCorePart
import org.meshtastic.feature.node.model.JenCoreRemoteAccess
import org.meshtastic.feature.node.model.JenCoreRole
import org.meshtastic.feature.node.model.JenCoreRoom
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.jenCorePasswordOrNull
import org.meshtastic.feature.node.model.jenCoreRoomNameOrNull
import org.meshtastic.feature.node.model.jenCoreRoomPostOrNull
import org.meshtastic.feature.node.model.valueOrNull

/**
 * Who may log in to the node from a MeshCore app. The passwords can only be set on the connected radio: for any other
 * node they would cross the mesh.
 */
@Composable
internal fun JenCoreAccessCard(
    state: NexusJenCoreUiState,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val access = state.access?.value?.valueOrNull
    val local = state.target == NexusTarget.Local
    NexusConfigCard(
        title = stringResource(Res.string.nexus_jc_access),
        trailing = {
            TextButton(onClick = { onRead(JenCoreAccessCommands.ACCESS) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_read))
            }
        },
    ) {
        NexusNote(stringResource(Res.string.nexus_jc_access_text))
        if (state.access?.value == JenCorePart.NotBuilt) {
            NexusNote(stringResource(Res.string.nexus_jc_access_not_built), error = true)
        } else {
            access?.let { NexusNote(stringResource(Res.string.nexus_jc_access_clients, it.clients)) }
            if (!local) NexusNote(stringResource(Res.string.nexus_secret_local_only))
            JenCoreRole.entries.forEach { role ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                RoleSettings(role, access, local, ready, onCommand)
            }
        }
    }
}

private val JenCoreRole.titleRes: StringResource
    get() =
        when (this) {
            JenCoreRole.ADMIN -> Res.string.nexus_jc_access_admin
            JenCoreRole.GUEST -> Res.string.nexus_jc_access_guest
            JenCoreRole.READONLY -> Res.string.nexus_jc_access_readonly
        }

private val JenCoreRole.textRes: StringResource
    get() =
        when (this) {
            JenCoreRole.ADMIN -> Res.string.nexus_jc_access_admin_text
            JenCoreRole.GUEST -> Res.string.nexus_jc_access_guest_text
            JenCoreRole.READONLY -> Res.string.nexus_jc_access_readonly_text
        }

@Composable
private fun RoleSettings(
    role: JenCoreRole,
    access: JenCoreRemoteAccess?,
    local: Boolean,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val passwordSet =
        when (role) {
            JenCoreRole.ADMIN -> access?.adminPassword
            JenCoreRole.GUEST -> access?.guestPassword
            JenCoreRole.READONLY -> access?.readOnlyPassword
        }
    val openWarning = stringResource(Res.string.nexus_jc_access_guest_open)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (role == JenCoreRole.READONLY) {
            Text(stringResource(role.titleRes), style = MaterialTheme.typography.bodyLarge)
            NexusNote(stringResource(role.textRes))
        } else {
            ToggleRow(
                title = stringResource(role.titleRes),
                text = stringResource(role.textRes),
                state = if (role == JenCoreRole.ADMIN) access?.adminOn else access?.guestOn,
                enabled = ready,
            ) { on ->
                // Without a password, or with nobody knowing whether there is one, a guest login is open to anyone.
                val warn = role == JenCoreRole.GUEST && on && passwordSet != true
                val command = JenCoreAccessCommands.login(role, on)
                onCommand(NexusPendingCommand(command, if (warn) listOf(openWarning) else emptyList()))
            }
        }
        if (role == JenCoreRole.GUEST && access?.guestOn == true && !access.guestPassword) {
            NexusNote(openWarning, error = true)
        }
        PasswordForm(
            isSet = passwordSet,
            local = local,
            ready = ready,
            onSet = { onCommand(NexusPendingCommand(JenCoreAccessCommands.password(role, it))) },
        )
    }
}

/** Sets or clears a password. What is typed is held only while the form is on screen, and never saved. */
@Composable
private fun PasswordForm(isSet: Boolean?, local: Boolean, ready: Boolean, onSet: (String?) -> Unit) {
    var password by remember { mutableStateOf("") }
    val valid = jenCorePasswordOrNull(password)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isSet != null) {
            NexusNote(
                stringResource(if (isSet) Res.string.nexus_jc_password_is_set else Res.string.nexus_jc_password_none),
            )
        }
        if (local) {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.nexus_jc_password_new)) },
                supportingText = { Text(stringResource(Res.string.nexus_jc_password_hint)) },
                isError = password.isNotEmpty() && valid == null,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        valid?.let(onSet)
                        password = ""
                    },
                    enabled = ready && valid != null,
                ) {
                    Text(stringResource(Res.string.nexus_jc_password_set))
                }
                OutlinedButton(onClick = { onSet(null) }, enabled = ready && isSet != false) {
                    Text(stringResource(Res.string.nexus_jc_password_clear))
                }
            }
        }
    }
}

/** The MeshCore room the node hosts: its state, who gets in, its name, and what the room itself can send. */
@Composable
internal fun JenCoreRoomCard(
    state: NexusJenCoreUiState,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val room = state.room?.value?.valueOrNull
    NexusConfigCard(
        title = stringResource(Res.string.nexus_jc_room),
        trailing = {
            TextButton(onClick = { onRead(JenCoreAccessCommands.ROOM) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_read))
            }
        },
    ) {
        NexusNote(stringResource(Res.string.nexus_jc_room_text))
        if (state.room?.value == JenCorePart.NotBuilt) {
            NexusNote(stringResource(Res.string.nexus_jc_room_not_built), error = true)
        } else {
            room?.let { RoomFacts(it) }
            RoomSwitches(room, ready, onCommand)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RoomPasswords(room, state.target == NexusTarget.Local, ready, onCommand)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RoomTexts(ready, onCommand)
            RoomActions(room, ready, onCommand)
        }
    }
}

@Composable
private fun RoomFacts(room: JenCoreRoom) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(stringResource(Res.string.nexus_jc_room_members), room.members.toString(), Modifier.weight(1f))
            StatTile(stringResource(Res.string.nexus_jc_room_posts), room.posts.toString(), Modifier.weight(1f))
        }
        NexusNote(
            listOfNotNull(
                room.name ?: stringResource(Res.string.nexus_jc_room_default_name),
                room.key?.let { stringResource(Res.string.nexus_jc_room_key, it) },
            )
                .joinToString(" · "),
        )
    }
}

@Composable
private fun RoomSwitches(room: JenCoreRoom?, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val openWarning = stringResource(Res.string.nexus_jc_room_open_warn)
    val kickWarning = stringResource(Res.string.nexus_jc_room_kicks)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleRow(
            title = stringResource(Res.string.nexus_jc_room_on),
            text = stringResource(Res.string.nexus_jc_room_on_text),
            state = room?.on,
            enabled = ready,
        ) {
            onCommand(NexusPendingCommand(JenCoreAccessCommands.room(it)))
        }
        ToggleRow(
            title = stringResource(Res.string.nexus_jc_room_open),
            text = stringResource(Res.string.nexus_jc_room_open_text),
            state = room?.open,
            enabled = ready,
        ) { open ->
            val warnings = if (open) listOf(openWarning, kickWarning) else listOf(kickWarning)
            onCommand(NexusPendingCommand(JenCoreAccessCommands.roomOpen(open), warnings))
        }
    }
}

@Composable
private fun RoomPasswords(
    room: JenCoreRoom?,
    local: Boolean,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!local) NexusNote(stringResource(Res.string.nexus_secret_local_only))
        Text(stringResource(Res.string.nexus_jc_room_password), style = MaterialTheme.typography.bodyLarge)
        NexusNote(stringResource(Res.string.nexus_jc_room_kicks))
        PasswordForm(
            isSet = room?.password,
            local = local,
            ready = ready,
            onSet = { onCommand(NexusPendingCommand(JenCoreAccessCommands.roomPassword(it))) },
        )
        Text(stringResource(Res.string.nexus_jc_room_admin_password), style = MaterialTheme.typography.bodyLarge)
        NexusNote(stringResource(Res.string.nexus_jc_room_admin_password_text))
        PasswordForm(
            isSet = room?.adminPassword,
            local = local,
            ready = ready,
            onSet = { onCommand(NexusPendingCommand(JenCoreAccessCommands.roomAdminPassword(it))) },
        )
    }
}

@Composable
private fun RoomTexts(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextForm(
            label = stringResource(Res.string.nexus_jc_room_name),
            button = stringResource(Res.string.nexus_jc_set),
            ready = ready,
            check = ::jenCoreRoomNameOrNull,
            onSend = { onCommand(NexusPendingCommand(JenCoreAccessCommands.roomName(it))) },
        )
        TextForm(
            label = stringResource(Res.string.nexus_jc_room_post),
            button = stringResource(Res.string.send),
            ready = ready,
            check = ::jenCoreRoomPostOrNull,
            onSend = { onCommand(NexusPendingCommand(JenCoreAccessCommands.roomPost(it))) },
        )
    }
}

/** One line of text with its button; [check] gives the text to send, or null when the firmware would refuse it. */
@Composable
private fun TextForm(
    label: String,
    button: String,
    ready: Boolean,
    check: (String) -> String?,
    onSend: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val valid = check(text)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.replace("\n", " ") },
            label = { Text(label) },
            isError = text.isNotBlank() && valid == null,
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = {
                valid?.let(onSend)
                text = ""
            },
            enabled = ready && valid != null,
        ) {
            Text(button)
        }
    }
}

@Composable
private fun RoomActions(room: JenCoreRoom?, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val resetWarning = stringResource(Res.string.nexus_jc_room_reset_warn)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(false, true).forEach { flood ->
            OutlinedButton(
                onClick = { onCommand(NexusPendingCommand(JenCoreAccessCommands.roomAdvert(flood))) },
                enabled = ready && room?.on != false,
            ) {
                Text(
                    stringResource(
                        if (flood) Res.string.nexus_jc_room_advert_flood else Res.string.nexus_jc_room_advert_local,
                    ),
                )
            }
        }
        OutlinedButton(
            onClick = { onCommand(NexusPendingCommand(JenCoreAccessCommands.ROOM_RESET, listOf(resetWarning))) },
            enabled = ready,
        ) {
            Text(stringResource(Res.string.nexus_jc_room_reset), color = MaterialTheme.colorScheme.error)
        }
    }
}
