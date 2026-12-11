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
/*
 * Modified by Jentastic contributors in 2026; the git history has the details.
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
package org.meshtastic.feature.messaging.navigation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.navigation.ContactsRoute
import org.meshtastic.core.navigation.NodesRoute
import org.meshtastic.core.navigation.SettingsRoute
import org.meshtastic.core.navigation.replaceLast
import org.meshtastic.core.ui.component.MeshCorePane
import org.meshtastic.core.ui.component.ScrollToTopEvent
import org.meshtastic.feature.messaging.QuickChatScreen
import org.meshtastic.feature.messaging.QuickChatViewModel
import org.meshtastic.feature.messaging.games.chess.ChessGameScreen
import org.meshtastic.feature.messaging.games.chess.ChessGameSelectionScreen
import org.meshtastic.feature.messaging.games.chess.ChessGameViewModel
import org.meshtastic.feature.messaging.games.fleet.FleetGameScreen
import org.meshtastic.feature.messaging.games.fleet.FleetGameSelectionScreen
import org.meshtastic.feature.messaging.games.fleet.FleetGameViewModel
import org.meshtastic.feature.messaging.games.mines.MinesGameScreen
import org.meshtastic.feature.messaging.games.mines.MinesGameSelectionScreen
import org.meshtastic.feature.messaging.games.mines.MinesGameViewModel
import org.meshtastic.feature.messaging.games.rememberGamesUnlocked
import org.meshtastic.feature.messaging.ui.contact.AdaptiveContactsScreen
import org.meshtastic.feature.messaging.ui.contact.ContactsViewModel
import org.meshtastic.feature.messaging.ui.sharing.ShareScreen

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Suppress("LongMethod")
fun EntryProviderScope<NavKey>.contactsGraph(
    backStack: NavBackStack<NavKey>,
    scrollToTopEvents: Flow<ScrollToTopEvent> = MutableSharedFlow(),
    // Routed through the app-shell UIViewModel so pending imports land on the same instance
    // observed by SharedDialogs. The entry must NOT resolve its own UIViewModel via koinViewModel()
    // because rememberViewModelStoreNavEntryDecorator gives each NavKey its own ViewModelStore,
    // which would split the producer and consumer of requestChannelSet / sharedContactRequested.
    // Mandatory: a no-op default can silently recreate the ownership regression by hiding a
    // missing wiring at a call site. Callers must wire the app-shell handler explicitly.
    onHandleDeepLink: (CommonUri, onInvalid: () -> Unit) -> Unit,
    // The MeshCore side of the conversation list; null leaves the list without protocol tabs.
    meshCore: MeshCorePane? = null,
) {
    entry<ContactsRoute.Contacts>(metadata = { ListDetailSceneStrategy.listPane() }) {
        ContactsEntryContent(
            backStack = backStack,
            scrollToTopEvents = scrollToTopEvents,
            onHandleDeepLink = onHandleDeepLink,
            meshCore = meshCore,
        )
    }

    entry<ContactsRoute.Messages>(metadata = { ListDetailSceneStrategy.detailPane() }) { args ->
        val contactKey = args.contactKey
        val messageViewModel: org.meshtastic.feature.messaging.MessageViewModel =
            koinViewModel(key = "messages-$contactKey")
        messageViewModel.setContactKey(contactKey)
        // Null callbacks remove the game actions from the message UI entirely while the games are locked.
        val gamesUnlocked = rememberGamesUnlocked()

        org.meshtastic.feature.messaging.MessageScreen(
            contactKey = contactKey,
            message = args.message,
            viewModel = messageViewModel,
            navigateToNodeDetails = { id -> backStack.add(NodesRoute.NodeDetail(id)) },
            onOpenGames = if (gamesUnlocked) { nodeId -> backStack.add(ContactsRoute.GameSelection(nodeId)) } else null,
            onOpenMines =
            if (gamesUnlocked) { nodeId -> backStack.add(ContactsRoute.MinesGameSelection(nodeId)) } else null,
            onOpenFleet =
            if (gamesUnlocked) { nodeId -> backStack.add(ContactsRoute.FleetGameSelection(nodeId)) } else null,
            navigateToQuickChatOptions =
            dropUnlessResumed { backStack.add(org.meshtastic.core.navigation.ContactsRoute.QuickChat) },
            navigateToFilterSettings = dropUnlessResumed { backStack.add(SettingsRoute.FilterSettings) },
            onNavigateBack = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }

    entry<ContactsRoute.GameSelection>(metadata = { ListDetailSceneStrategy.detailPane() }) { args ->
        val viewModel: ChessGameViewModel = koinViewModel { parametersOf("") }
        ChessGameSelectionScreen(
            nodeId = args.nodeId,
            viewModel = viewModel,
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
            onStartGame = { gameId -> backStack.replaceLast(ContactsRoute.ChessGame(gameId)) },
        )
    }

    entry<ContactsRoute.ChessGame>(metadata = { ListDetailSceneStrategy.detailPane() }) { args ->
        val viewModel: ChessGameViewModel = koinViewModel { parametersOf(args.gameId) }
        ChessGameScreen(
            viewModel = viewModel,
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }

    entry<ContactsRoute.MinesGameSelection>(metadata = { ListDetailSceneStrategy.detailPane() }) { args ->
        val viewModel: MinesGameViewModel = koinViewModel { parametersOf("") }
        MinesGameSelectionScreen(
            nodeId = args.nodeId,
            viewModel = viewModel,
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
            onStartGame = { gameId -> backStack.replaceLast(ContactsRoute.MinesGame(gameId)) },
        )
    }

    entry<ContactsRoute.MinesGame>(metadata = { ListDetailSceneStrategy.detailPane() }) { args ->
        val viewModel: MinesGameViewModel = koinViewModel { parametersOf(args.gameId) }
        MinesGameScreen(
            viewModel = viewModel,
            onNavigateBack = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }

    entry<ContactsRoute.FleetGameSelection>(metadata = { ListDetailSceneStrategy.detailPane() }) { args ->
        val viewModel: FleetGameViewModel = koinViewModel { parametersOf("") }
        FleetGameSelectionScreen(
            nodeId = args.nodeId,
            viewModel = viewModel,
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
            onStartGame = { gameId -> backStack.replaceLast(ContactsRoute.FleetGame(gameId)) },
        )
    }

    entry<ContactsRoute.FleetGame>(metadata = { ListDetailSceneStrategy.detailPane() }) { args ->
        val viewModel: FleetGameViewModel = koinViewModel { parametersOf(args.gameId) }
        FleetGameScreen(
            viewModel = viewModel,
            onNavigateBack = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }

    entry<ContactsRoute.Share>(metadata = { ListDetailSceneStrategy.extraPane() }) { args ->
        val message = args.message
        val viewModel = koinViewModel<ContactsViewModel>()
        ShareScreen(
            viewModel = viewModel,
            onConfirm = { contactKey -> backStack.replaceLast(ContactsRoute.Messages(contactKey, message)) },
            onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() },
        )
    }

    entry<ContactsRoute.QuickChat>(metadata = { ListDetailSceneStrategy.extraPane() }) {
        val viewModel = koinViewModel<QuickChatViewModel>()
        QuickChatScreen(viewModel = viewModel, onNavigateUp = dropUnlessResumed { backStack.removeLastOrNull() })
    }
}

@Composable
@NonRestartableComposable
fun ContactsEntryContent(
    backStack: NavBackStack<NavKey>,
    scrollToTopEvents: Flow<ScrollToTopEvent>,
    onHandleDeepLink: (CommonUri, onInvalid: () -> Unit) -> Unit,
    meshCore: MeshCorePane? = null,
) {
    AdaptiveContactsScreen(
        backStack = backStack,
        scrollToTopEvents = scrollToTopEvents,
        onHandleDeepLink = onHandleDeepLink,
        meshCore = meshCore,
    )
}
