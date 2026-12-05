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
package org.meshtastic.feature.messaging.games.chess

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
class ChessGameViewModel(
    private val coordinator: ChessGameCoordinator,
    private val nodeRepository: NodeRepository,
    private val snackbarManager: SnackbarManager,
    @InjectedParam private val gameId: String,
) : ViewModel() {
    private val errorEvents = errorEventFlow()

    val invitations = coordinator.invitations
    val gamesChannelAvailable: StateFlow<Boolean> = coordinator.gamesChannelAvailable.stateInWhileSubscribed(false)
    val game: StateFlow<ChessGameSession?> =
        coordinator.games.map { it[gameId] }.stateInWhileSubscribed(initialValue = null)

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            errorEvents.collect { snackbarManager.showSnackbar(MessagingUiTextResolver.resolve(it)) }
        }
    }

    fun getNode(userId: String): Node = nodeRepository.getNode(userId)

    fun invite(
        node: Node,
        opponentName: String,
        dialect: ChessDialect,
        transport: ChessTransport,
        onInvited: (String) -> Unit,
    ) = safeLaunch(errorEvents = errorEvents, tag = "chessInvite") {
        val id = coordinator.invite(node, opponentName, dialect, transport)
        onInvited(id)
    }

    fun respondToInvitation(invitationGameId: String, accept: Boolean, onAccepted: (String) -> Unit = {}) =
        safeLaunch(errorEvents = errorEvents, tag = "chessInvitationResponse") {
            val responded =
                if (accept) {
                    coordinator.acceptInvitation(invitationGameId)
                } else {
                    coordinator.declineInvitation(invitationGameId)
                }
            if (responded && accept) onAccepted(invitationGameId)
        }

    fun playMove(move: ChessMove) =
        safeLaunch(errorEvents = errorEvents, tag = "chessMove") { coordinator.playMove(gameId, move) }

    fun resign() = safeLaunch(errorEvents = errorEvents, tag = "chessResign") { coordinator.resign(gameId) }

    fun offerDraw() = safeLaunch(errorEvents = errorEvents, tag = "chessOfferDraw") { coordinator.offerDraw(gameId) }

    @Suppress("FunctionSignature")
    fun respondToDraw(accept: Boolean) = safeLaunch(errorEvents = errorEvents, tag = "chessRespondDraw") {
        coordinator.respondToDraw(gameId, accept)
    }

    fun claimDraw(outcome: ClaimableDraw) =
        safeLaunch(errorEvents = errorEvents, tag = "chessClaimDraw") { coordinator.claimDraw(gameId, outcome) }

    fun checkTurnTimeout(now: Long) =
        safeLaunch(errorEvents = errorEvents, tag = "chessTurnTimeout") { coordinator.checkTurnTimeout(gameId, now) }
}
