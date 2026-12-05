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
package org.meshtastic.feature.messaging.games.mines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.model.Node
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.ui.util.SnackbarManager
import org.meshtastic.core.ui.viewmodel.errorEventFlow
import org.meshtastic.core.ui.viewmodel.safeLaunch
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.messaging.MessagingUiTextResolver

@KoinViewModel
class MinesGameViewModel(
    private val coordinator: MinesGameCoordinator,
    private val nodeRepository: NodeRepository,
    private val snackbarManager: SnackbarManager,
    @InjectedParam private val gameId: String,
) : ViewModel() {
    private val errors = errorEventFlow()

    val invitations = coordinator.invitations
    val gamesChannelAvailable: StateFlow<Boolean> = coordinator.gamesChannelAvailable.stateInWhileSubscribed(false)
    val game: StateFlow<MinesSession?> =
        coordinator.games.map { it[gameId] }.stateInWhileSubscribed(initialValue = null)

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            errors.collect { snackbarManager.showSnackbar(MessagingUiTextResolver.resolve(it)) }
        }
    }

    fun getNode(userId: String): Node = nodeRepository.getNode(userId)

    fun invite(
        node: Node,
        opponentName: String,
        dialect: MinesDialect,
        transport: MinesTransport,
        onInvited: (String) -> Unit,
    ) = safeLaunch(errorEvents = errors, tag = "minesInvite") {
        onInvited(coordinator.invite(node, opponentName, dialect, transport))
    }

    fun respondToInvitation(invitationGameId: String, accept: Boolean, onAccepted: (String) -> Unit = {}) =
        safeLaunch(errorEvents = errors, tag = "minesInvitationResponse") {
            coordinator.respond(invitationGameId, accept)
            if (accept) onAccepted(invitationGameId)
        }

    fun reveal(cell: Int) = safeLaunch(errorEvents = errors, tag = "minesReveal") { coordinator.reveal(gameId, cell) }

    fun retry() = safeLaunch(errorEvents = errors, tag = "minesRetry") { coordinator.retry(gameId) }

    fun resign() = safeLaunch(errorEvents = errors, tag = "minesResign") { coordinator.resign(gameId) }
}
