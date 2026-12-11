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
package org.meshtastic.feature.node.jencore.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.companion_need_name_note
import org.meshtastic.core.resources.companion_no_chats_or_channels
import org.meshtastic.core.ui.component.MeshCorePane
import org.meshtastic.feature.node.jencore.RawContactsTab

/** The MeshCore side of the Messages tab: the companion's chats and channels in one list. */
fun companionChatsPane(onOpenChat: (String) -> Unit): MeshCorePane = MeshCorePane(
    unread = {
        val data by koinViewModel<CompanionViewModel>().data.collectAsStateWithLifecycle()
        totalUnread(data)
    },
    content = { CompanionChatList(onOpenChat = onOpenChat) },
)

/** The MeshCore side of the Nodes tab: the contacts the companion has heard, with a Message action. */
fun companionContactsPane(onOpenChat: (String) -> Unit): MeshCorePane =
    MeshCorePane(content = { CompanionContactList(onOpenChat = onOpenChat) })

@Composable
private fun CompanionChatList(onOpenChat: (String) -> Unit, viewModel: CompanionViewModel = koinViewModel()) {
    val data by viewModel.data.collectAsStateWithLifecycle()
    val rows = remember(data) { chatAndChannelRows(data) }
    Column(modifier = Modifier.fillMaxSize()) {
        if (data.profile.name.isBlank()) Note(stringResource(Res.string.companion_need_name_note))
        if (rows.isEmpty()) Note(stringResource(Res.string.companion_no_chats_or_channels))
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(rows, key = { it.conversation }) { row ->
                ChatRow(row = row, onClick = { onOpenChat(row.conversation) })
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CompanionContactList(onOpenChat: (String) -> Unit, viewModel: CompanionViewModel = koinViewModel()) {
    val heard by viewModel.heard.collectAsStateWithLifecycle()
    val opened by viewModel.open.collectAsStateWithLifecycle()
    val openChat by rememberUpdatedState(onOpenChat)
    // "Message" adds the contact and then names its conversation; here that conversation is a page of its own.
    LaunchedEffect(opened) {
        opened?.let {
            viewModel.openConversation(null)
            openChat(it)
        }
    }
    Box(modifier = Modifier.fillMaxSize()) { RawContactsTab(contacts = heard, onMessage = viewModel::message) }
}

/** One companion conversation as a page of its own, for the chats opened from the Messages and Nodes tabs. */
@Suppress("ViewModelForwarding") // The chat page is the companion tab's own, which takes the view model.
@Composable
fun CompanionChatScreen(
    conversation: String,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CompanionViewModel = koinViewModel(),
) {
    Scaffold(modifier = modifier) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            CompanionChatPage(
                viewModel = viewModel,
                conversation = conversation,
                onManage = null,
                onTrace = null,
                onBack = onNavigateUp,
            )
        }
    }
}
