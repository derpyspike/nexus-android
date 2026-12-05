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
package org.meshtastic.feature.node.jencore.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.close
import org.meshtastic.core.resources.meshcore_admin_app_key
import org.meshtastic.core.resources.meshcore_admin_bad_key
import org.meshtastic.core.resources.meshcore_admin_how
import org.meshtastic.core.resources.meshcore_admin_identity_loading
import org.meshtastic.core.resources.meshcore_admin_identity_unavailable
import org.meshtastic.core.resources.meshcore_admin_room_note
import org.meshtastic.core.resources.meshcore_admin_title
import org.meshtastic.core.ui.component.CopyIconButton
import org.meshtastic.core.ui.icon.Close
import org.meshtastic.core.ui.icon.MeshtasticIcons

private const val KEY_PREVIEW_CHARS = 8

/** A key shortened to its first and last characters, enough to compare by eye. */
internal fun shortKey(hex: String): String = if (hex.length <= 2 * KEY_PREVIEW_CHARS) {
    hex
} else {
    "${hex.take(KEY_PREVIEW_CHARS)}…${hex.takeLast(KEY_PREVIEW_CHARS)}"
}

/** Full-screen remote admin for one MeshCore repeater or room server. */
@Composable
fun RepeaterAdminDialog(
    contact: RawTunnelContact,
    onDismiss: () -> Unit,
    names: MeshCoreHashNames = MeshCoreHashNames.EMPTY,
) {
    val viewModel: RepeaterAdminViewModel = koinViewModel()
    val identity by viewModel.identity.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val trusted by viewModel.trusted.collectAsStateWithLifecycle()
    val keyHex = contact.publicKey.hex()
    var usable by remember(keyHex) { mutableStateOf(true) }
    val ready = identity is AdminIdentity.Ready
    LaunchedEffect(ready, keyHex) { if (ready) usable = viewModel.open(contact) }
    val actions =
        AdminActions(
            onTrust = { viewModel.trust(keyHex) },
            onLogin = { password -> viewModel.login(keyHex, password) },
            onStatus = { viewModel.requestStatus(keyHex) },
            onCli = { command -> viewModel.sendCli(keyHex, command) },
            onQuery = { query -> viewModel.query(keyHex, query) },
        )
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxSize().imePadding()) {
                AdminTopBar(title = stringResource(Res.string.meshcore_admin_title, contact.name), onClose = onDismiss)
                AdminBody(
                    contact = contact,
                    identity = identity,
                    session = sessions[keyHex],
                    trusted = keyHex in trusted,
                    usable = usable,
                    actions = actions,
                    names = names,
                )
            }
        }
    }
}

/** What the admin page can ask the view model to do for the open node. */
internal data class AdminActions(
    val onTrust: () -> Unit,
    val onLogin: (String) -> Unit,
    val onStatus: () -> Unit,
    val onCli: (String) -> Unit,
    val onQuery: (GuestQuery) -> Unit,
)

@Composable
private fun AdminTopBar(title: String, onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(imageVector = MeshtasticIcons.Close, contentDescription = stringResource(Res.string.close))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun AdminBody(
    contact: RawTunnelContact,
    identity: AdminIdentity,
    session: RepeaterSession?,
    trusted: Boolean,
    usable: Boolean,
    actions: AdminActions,
    names: MeshCoreHashNames,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { NodeCard(contact = contact, identity = identity) }
        when {
            identity is AdminIdentity.Loading ->
                item { Note(stringResource(Res.string.meshcore_admin_identity_loading)) }

            identity is AdminIdentity.Unavailable ->
                item { Note(stringResource(Res.string.meshcore_admin_identity_unavailable), error = true) }

            !usable -> item { Note(stringResource(Res.string.meshcore_admin_bad_key), error = true) }

            session == null -> Unit

            !trusted -> item { TrustCard(keyHex = session.publicKeyHex, onTrust = actions.onTrust) }

            else -> {
                item { LoginCard(session = session, onLogin = actions.onLogin) }
                if (session.login == RequestState.ANSWERED) {
                    item { StatusCard(session = session, onRefresh = actions.onStatus) }
                    item { GuestInfoCard(session = session, names = names, onQuery = actions.onQuery) }
                    item { ConsoleCard(session = session, onSend = actions.onCli) }
                }
            }
        }
    }
}

@Composable
internal fun AdminCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
internal fun Note(text: String, error: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun NodeCard(contact: RawTunnelContact, identity: AdminIdentity) {
    val keyHex = contact.publicKey.hex()
    AdminCard {
        Text(
            text = "${contact.name} · ${meshCoreNodeTypeName(contact.nodeType)}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer(modifier = Modifier.weight(1f)) {
                Text(text = keyHex, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
            }
            CopyIconButton(valueToCopy = keyHex)
        }
        if (identity is AdminIdentity.Ready) {
            Text(
                text = stringResource(Res.string.meshcore_admin_app_key, shortKey(identity.publicKeyHex)),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Note(stringResource(Res.string.meshcore_admin_how))
        if (contact.nodeType == RepeaterAdminEngine.MESHCORE_ROOM) {
            Note(stringResource(Res.string.meshcore_admin_room_note))
        }
    }
}
