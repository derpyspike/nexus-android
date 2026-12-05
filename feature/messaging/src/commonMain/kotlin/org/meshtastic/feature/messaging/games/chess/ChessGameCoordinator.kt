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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.ContactKey
import org.meshtastic.core.model.Message
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.util.getChannel
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.PacketRepository
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.usecase.SendMessageOutcome
import org.meshtastic.core.repository.usecase.SendMessageUseCase

enum class ChessGamePhase {
    INVITING,
    PLAYING,
    DECLINED,
    FINISHED,
}

enum class ChessFinishReason {
    CHECKMATE,
    STALEMATE,
    DRAW_AGREED,
    DRAW_CLAIMED,
    RESIGNATION,
    TIMEOUT,
    INSUFFICIENT_MATERIAL,
}

data class ChessGameResult(val reason: ChessFinishReason, val winner: ChessSide?, val loser: ChessSide? = null)

data class ChessGameSession(
    val gameId: String,
    val contactKey: String,
    val opponentNodeNum: Int,
    val opponentName: String,
    val localSide: ChessSide,
    val phase: ChessGamePhase,
    val dialect: ChessDialect,
    val transport: ChessTransport,
    val position: ChessPosition = ChessPosition.initial(),
    val ply: Int = 0,
    val turnDeadlineMillis: Long? = null,
    val drawOfferedBy: ChessSide? = null,
    val result: ChessGameResult? = null,
) {
    val isLocalTurn: Boolean
        get() = phase == ChessGamePhase.PLAYING && position.sideToMove == localSide

    val isTerminal: Boolean
        get() = phase == ChessGamePhase.FINISHED || phase == ChessGamePhase.DECLINED
}

data class ChessInvitation(
    val gameId: String,
    val contactKey: String,
    val opponentNodeNum: Int,
    val opponentName: String,
    val dialect: ChessDialect,
    val transport: ChessTransport,
)

/**
 * Coordinates chess sessions over direct messages or a channel named `Games`.
 *
 * The chat database is the durable event log: replaying a conversation restores invitations, moves, offers and results
 * after a process restart. Both the original `CHESS/1` protocol and the more compact `JCHESS/1` protocol are decoded;
 * outgoing commands use the dialect selected when the game was created.
 */
@Single
@Suppress("TooManyFunctions")
class ChessGameCoordinator(
    private val packetRepository: PacketRepository,
    private val nodeRepository: NodeRepository,
    private val radioConfigRepository: RadioConfigRepository,
    private val sendMessageUseCase: SendMessageUseCase,
) {
    private val mutex = Mutex()
    private val lastSeenMessageByContact = mutableMapOf<String, Long>()
    private val _games = MutableStateFlow<Map<String, ChessGameSession>>(emptyMap())
    private val _invitations = MutableStateFlow<Map<String, ChessInvitation>>(emptyMap())

    val games = _games.asStateFlow()
    val invitations = _invitations.asStateFlow()

    /** Whether the radio has a channel named Games, so the invite screen can offer that transport. */
    val gamesChannelAvailable: Flow<Boolean> =
        radioConfigRepository.channelSetFlow.map { it.gamesChannelKey() != null }.distinctUntilChanged()

    /** Collect for the lifetime of the app shell so invitations are noticed outside the chat screen. */
    suspend fun observeMessages() {
        combine(
            packetRepository.getContacts(),
            radioConfigRepository.channelSetFlow,
            nodeRepository.ourNodeInfo,
        ) { contacts, channelSet, ourNode ->
            if (ourNode == null) {
                emptyList()
            } else {
                val gamesChannel = channelSet.gamesChannelKey()
                contacts.keys.filter { isDirectConversation(it) || it == gamesChannel }.sorted()
            }
        }
            .distinctUntilChanged()
            .flatMapLatest(::messageFlows)
            .collect { (contactKey, messages) ->
                mutex.withLock {
                    for (message in messages.sortedBy(Message::uuid)) {
                        val lastSeen = lastSeenMessageByContact[contactKey] ?: 0L
                        if (message.uuid <= lastSeen) continue
                        lastSeenMessageByContact[contactKey] = message.uuid
                        processMessage(contactKey, message)
                    }
                }
            }
    }

    /** The same conversation "Send private message" opens. */
    fun directMessageContactKey(node: Node): String = privateMessageContactKey(node, nodeRepository.ourNodeInfo.value)

    suspend fun hasGamesChannel(): Boolean = radioConfigRepository.channelSetFlow.first().gamesChannelKey() != null

    suspend fun invite(node: Node, opponentName: String, dialect: ChessDialect, transport: ChessTransport): String =
        mutex.withLock {
            require(node.user.id.startsWith(NODE_ID_PREFIX)) { "A direct node is required for chess" }
            require(transport == ChessTransport.DIRECT || dialect == ChessDialect.JENTASTIC_V1) {
                "The legacy protocol only supports direct messages"
            }
            val contactKey =
                when (transport) {
                    ChessTransport.DIRECT -> privateMessageContactKey(node, nodeRepository.ourNodeInfo.value)

                    ChessTransport.GAMES_CHANNEL ->
                        radioConfigRepository.channelSetFlow.first().gamesChannelKey()
                            ?: error("Create a channel named Games first")
                }
            val gameId = newGameId(dialect)
            val command =
                ChessCommand.Invite(
                    gameId,
                    transport,
                    targetNodeId = node.user.id.takeIf { transport == ChessTransport.GAMES_CHANNEL },
                )
            sendCommand(contactKey, command, dialect)
            putGame(
                ChessGameSession(
                    gameId = gameId,
                    contactKey = contactKey,
                    opponentNodeNum = node.num,
                    opponentName = opponentName,
                    localSide = ChessSide.WHITE,
                    phase = ChessGamePhase.INVITING,
                    dialect = dialect,
                    transport = transport,
                ),
            )
            gameId
        }

    suspend fun acceptInvitation(gameId: String): Boolean = mutex.withLock {
        val invitation = _invitations.value[gameId] ?: return@withLock false
        sendCommand(invitation.contactKey, ChessCommand.Accept(gameId), invitation.dialect)
        putGame(
            ChessGameSession(
                gameId = gameId,
                contactKey = invitation.contactKey,
                opponentNodeNum = invitation.opponentNodeNum,
                opponentName = invitation.opponentName,
                localSide = ChessSide.BLACK,
                phase = ChessGamePhase.PLAYING,
                dialect = invitation.dialect,
                transport = invitation.transport,
                turnDeadlineMillis = nowMillis + TURN_LIMIT_MILLIS,
            ),
        )
        _invitations.value = _invitations.value - gameId
        true
    }

    suspend fun declineInvitation(gameId: String): Boolean = mutex.withLock {
        val invitation = _invitations.value[gameId] ?: return@withLock false
        sendCommand(invitation.contactKey, ChessCommand.Decline(gameId), invitation.dialect)
        _invitations.value = _invitations.value - gameId
        true
    }

    suspend fun playMove(gameId: String, move: ChessMove): Boolean = mutex.withLock {
        val game = _games.value[gameId] ?: return@withLock false
        if (!game.isLocalTurn || isExpired(game, nowMillis)) return@withLock false
        val nextPosition = game.position.play(move) ?: return@withLock false
        val nextPly = game.ply + 1
        sendCommand(game.contactKey, ChessCommand.Move(gameId, nextPly, move), game.dialect)
        putGame(game.afterMove(nextPosition, nextPly, nowMillis))
        true
    }

    suspend fun resign(gameId: String): Boolean = mutex.withLock {
        val game = _games.value[gameId] ?: return@withLock false
        if (game.phase != ChessGamePhase.PLAYING) return@withLock false
        sendCommand(game.contactKey, ChessCommand.Resign(gameId), game.dialect)
        finish(game, ChessFinishReason.RESIGNATION, winner = game.localSide.opposite, loser = game.localSide)
        true
    }

    suspend fun offerDraw(gameId: String): Boolean = mutex.withLock {
        val game = _games.value[gameId] ?: return@withLock false
        if (game.phase != ChessGamePhase.PLAYING || game.drawOfferedBy != null) return@withLock false
        sendCommand(game.contactKey, ChessCommand.DrawOffer(gameId), game.dialect)
        putGame(game.copy(drawOfferedBy = game.localSide))
        true
    }

    suspend fun respondToDraw(gameId: String, accept: Boolean): Boolean = mutex.withLock {
        val game = _games.value[gameId] ?: return@withLock false
        if (game.phase != ChessGamePhase.PLAYING || game.drawOfferedBy != game.localSide.opposite) {
            return@withLock false
        }
        sendCommand(
            game.contactKey,
            if (accept) ChessCommand.DrawAccept(gameId) else ChessCommand.DrawDecline(gameId),
            game.dialect,
        )
        if (accept) {
            finish(game, ChessFinishReason.DRAW_AGREED, winner = null)
        } else {
            putGame(game.copy(drawOfferedBy = null))
        }
        true
    }

    suspend fun claimDraw(gameId: String, outcome: ClaimableDraw): Boolean = mutex.withLock {
        val game = _games.value[gameId] ?: return@withLock false
        if (game.phase != ChessGamePhase.PLAYING || game.position.sideToMove != game.localSide) return@withLock false
        val chessOutcome =
            when (outcome) {
                ClaimableDraw.THREEFOLD_REPETITION -> ChessOutcome.DRAW_THREEFOLD_REPETITION
                ClaimableDraw.FIFTY_MOVE_RULE -> ChessOutcome.DRAW_FIFTY_MOVE_RULE
            }
        val claimed = game.position.claimDraw(chessOutcome) ?: return@withLock false
        sendCommand(game.contactKey, ChessCommand.DrawClaim(gameId, outcome), game.dialect)
        putGame(game.copy(position = claimed, phase = ChessGamePhase.FINISHED, turnDeadlineMillis = null))
        true
    }

    suspend fun checkTurnTimeout(gameId: String, timeMillis: Long = nowMillis): Boolean = mutex.withLock {
        val game = _games.value[gameId] ?: return@withLock false
        if (game.phase != ChessGamePhase.PLAYING || !isExpired(game, timeMillis)) return@withLock false
        val loser = game.position.sideToMove
        sendCommand(game.contactKey, ChessCommand.Timeout(gameId, game.ply, loser), game.dialect)
        finish(game, ChessFinishReason.TIMEOUT, winner = loser.opposite, loser = loser)
        true
    }

    private fun messageFlows(contactKeys: List<String>): Flow<Pair<String, List<Message>>> {
        if (contactKeys.isEmpty()) return emptyFlow()
        return contactKeys
            .map { contactKey ->
                packetRepository
                    .getMessagesFrom(
                        contact = contactKey,
                        getNode = { userId -> nodeRepository.getNode(userId.orEmpty()) },
                    )
                    .map { messages -> contactKey to messages }
            }
            .merge()
    }

    private fun processMessage(contactKey: String, message: Message) {
        val decoded = ChessProtocol.decode(message.text) ?: return
        val command = decoded.command
        val game = _games.value[command.gameId]
        if (game != null && game.contactKey != contactKey) return
        when (command) {
            is ChessCommand.Invite -> processInvite(contactKey, message, command, decoded.dialect)

            is ChessCommand.Accept -> processAccept(contactKey, message, command, game, decoded.dialect)

            is ChessCommand.Decline -> processDecline(command, message, game)

            is ChessCommand.Move -> processMove(game, command, message)

            is ChessCommand.Moves -> processMoves(game, command, message)

            is ChessCommand.Resign ->
                if (game?.phase == ChessGamePhase.PLAYING && game.isOpponentMessage(message)) {
                    finish(
                        game,
                        ChessFinishReason.RESIGNATION,
                        winner = game.localSide,
                        loser = game.localSide.opposite,
                    )
                }

            is ChessCommand.DrawOffer ->
                if (game?.phase == ChessGamePhase.PLAYING && game.isOpponentMessage(message)) {
                    putGame(game.copy(drawOfferedBy = game.localSide.opposite))
                }

            is ChessCommand.DrawAccept ->
                if (game?.phase == ChessGamePhase.PLAYING && game.drawOfferedBy == game.localSide) {
                    finish(game, ChessFinishReason.DRAW_AGREED, winner = null)
                }

            is ChessCommand.DrawDecline ->
                if (game?.phase == ChessGamePhase.PLAYING && game.drawOfferedBy == game.localSide) {
                    putGame(game.copy(drawOfferedBy = null))
                }

            is ChessCommand.DrawClaim -> processDrawClaim(game, command, message)

            is ChessCommand.Timeout -> processTimeout(game, command, message)
        }
    }

    @Suppress("ReturnCount")
    private fun processInvite(
        contactKey: String,
        message: Message,
        command: ChessCommand.Invite,
        dialect: ChessDialect,
    ) {
        if (_games.value.containsKey(command.gameId) || _invitations.value.containsKey(command.gameId)) return
        if (message.fromLocal) {
            // The echo of an invitation this device sent (or a second client on the same account). For an outgoing
            // message `message.node` is us, so recover the opponent from the conversation or the channel target.
            val opponentId =
                if (command.transport == ChessTransport.GAMES_CHANNEL) {
                    command.targetNodeId
                } else {
                    ContactKey(contactKey).addressString
                } ?: return
            val opponentNum = NodeAddress.idToNum(opponentId) ?: return
            if (!_games.value.containsKey(command.gameId)) {
                putGame(
                    ChessGameSession(
                        gameId = command.gameId,
                        contactKey = contactKey,
                        opponentNodeNum = opponentNum,
                        opponentName = nodeRepository.getNode(opponentId).displayName(),
                        localSide = ChessSide.WHITE,
                        phase = ChessGamePhase.INVITING,
                        dialect = dialect,
                        transport = command.transport,
                    ),
                )
            }
            return
        }
        val ourNodeId = nodeRepository.ourNodeInfo.value?.user?.id ?: return
        if (
            command.transport == ChessTransport.GAMES_CHANNEL &&
            !command.targetNodeId.equals(ourNodeId, ignoreCase = true)
        ) {
            return
        }
        _invitations.value =
            _invitations.value +
            (
                command.gameId to
                    ChessInvitation(
                        gameId = command.gameId,
                        contactKey = contactKey,
                        opponentNodeNum = message.node.num,
                        opponentName = message.node.displayName(),
                        dialect = dialect,
                        transport = command.transport,
                    )
                )
    }

    private fun processAccept(
        contactKey: String,
        message: Message,
        command: ChessCommand.Accept,
        game: ChessGameSession?,
        dialect: ChessDialect,
    ) {
        val invitation = _invitations.value[command.gameId]
        if (message.fromLocal && game == null && invitation != null) {
            putGame(
                ChessGameSession(
                    gameId = command.gameId,
                    contactKey = contactKey,
                    opponentNodeNum = invitation.opponentNodeNum,
                    opponentName = invitation.opponentName,
                    localSide = ChessSide.BLACK,
                    phase = ChessGamePhase.PLAYING,
                    dialect = dialect,
                    transport = invitation.transport,
                    turnDeadlineMillis = nowMillis + TURN_LIMIT_MILLIS,
                ),
            )
            _invitations.value = _invitations.value - command.gameId
        } else if (!message.fromLocal && game?.phase == ChessGamePhase.INVITING && game.isOpponentMessage(message)) {
            putGame(
                game.copy(
                    phase = ChessGamePhase.PLAYING,
                    turnDeadlineMillis = nowMillis + TURN_LIMIT_MILLIS,
                ),
            )
        }
    }

    private fun processDecline(command: ChessCommand.Decline, message: Message, game: ChessGameSession?) {
        _invitations.value = _invitations.value - command.gameId
        if (!message.fromLocal && game?.phase == ChessGamePhase.INVITING && game.isOpponentMessage(message)) {
            putGame(game.copy(phase = ChessGamePhase.DECLINED))
        }
    }

    @Suppress("ReturnCount")
    private fun processMove(game: ChessGameSession?, command: ChessCommand.Move, message: Message) {
        if (game == null || !game.canApply(command.ply, message)) return
        if (isExpired(game, message.receivedTime)) {
            putGame(game.copy(phase = ChessGamePhase.FINISHED, result = timeoutResult(game.position.sideToMove)))
            return
        }
        val position = game.position.play(command.move) ?: return
        putGame(game.afterMove(position, command.ply, message.receivedTime))
    }

    @Suppress("ReturnCount")
    private fun processMoves(game: ChessGameSession?, command: ChessCommand.Moves, message: Message) {
        if (game == null || !game.canApplyRun(command, message)) return
        if (isExpired(game, message.receivedTime)) {
            putGame(game.copy(phase = ChessGamePhase.FINISHED, result = timeoutResult(game.position.sideToMove)))
            return
        }
        var position = game.position
        var ply = game.ply
        for (move in command.moves) {
            position = position.play(move) ?: return
            ply += 1
            if (position.outcome.isTerminal()) break
        }
        putGame(game.afterMove(position, ply, message.receivedTime))
    }

    private fun processDrawClaim(game: ChessGameSession?, command: ChessCommand.DrawClaim, message: Message) {
        if (game?.phase != ChessGamePhase.PLAYING || !game.isOpponentMessage(message)) return
        val outcome =
            when (command.outcome) {
                ClaimableDraw.THREEFOLD_REPETITION -> ChessOutcome.DRAW_THREEFOLD_REPETITION
                ClaimableDraw.FIFTY_MOVE_RULE -> ChessOutcome.DRAW_FIFTY_MOVE_RULE
            }
        game.position.claimDraw(outcome)?.let { claimed ->
            putGame(
                game.copy(
                    position = claimed,
                    phase = ChessGamePhase.FINISHED,
                    turnDeadlineMillis = null,
                    result = ChessGameResult(ChessFinishReason.DRAW_CLAIMED, winner = null),
                ),
            )
        }
    }

    private fun processTimeout(game: ChessGameSession?, command: ChessCommand.Timeout, message: Message) {
        if (game?.phase != ChessGamePhase.PLAYING || command.ply != game.ply) return
        if (!game.isOpponentMessage(message) || command.loser != game.position.sideToMove) return
        finish(game, ChessFinishReason.TIMEOUT, winner = command.loser.opposite, loser = command.loser)
    }

    private suspend fun sendCommand(contactKey: String, command: ChessCommand, dialect: ChessDialect) {
        when (sendMessageUseCase.invoke(ChessProtocol.encode(command, dialect), contactKey)) {
            is SendMessageOutcome.Queued -> Unit
            SendMessageOutcome.Refused -> error("The chess message was refused by the conversation")
        }
    }

    private fun putGame(game: ChessGameSession) {
        _games.value = _games.value + (game.gameId to game)
    }

    private fun finish(
        game: ChessGameSession,
        reason: ChessFinishReason,
        winner: ChessSide?,
        loser: ChessSide? = null,
    ) {
        putGame(
            game.copy(
                phase = ChessGamePhase.FINISHED,
                turnDeadlineMillis = null,
                drawOfferedBy = null,
                result = ChessGameResult(reason, winner, loser),
            ),
        )
    }

    private fun ChessGameSession.afterMove(position: ChessPosition, ply: Int, timeMillis: Long): ChessGameSession {
        val result = position.outcome.toResult(position.sideToMove)
        return copy(
            position = position,
            ply = ply,
            phase = if (result != null) ChessGamePhase.FINISHED else ChessGamePhase.PLAYING,
            turnDeadlineMillis = if (result != null) null else timeMillis + TURN_LIMIT_MILLIS,
            drawOfferedBy = null,
            result = result,
        )
    }

    @Suppress("FunctionSignature")
    private fun ChessGameSession.canApplyRun(command: ChessCommand.Moves, message: Message): Boolean =
        phase == ChessGamePhase.PLAYING &&
            command.startPly == ply + 1 &&
            isOpponentMessage(message) &&
            position.sideToMove != localSide

    @Suppress("FunctionSignature")
    private fun ChessGameSession.canApply(ply: Int, message: Message): Boolean = phase == ChessGamePhase.PLAYING &&
        ply == this.ply + 1 &&
        (
            (message.fromLocal && position.sideToMove == localSide) ||
                (!message.fromLocal && isOpponentMessage(message) && position.sideToMove != localSide)
            )

    private fun ChessGameSession.isOpponentMessage(message: Message): Boolean =
        !message.fromLocal && message.node.num == opponentNodeNum

    private fun isExpired(game: ChessGameSession, timeMillis: Long): Boolean =
        game.turnDeadlineMillis?.let { timeMillis >= it } == true

    private fun timeoutResult(loser: ChessSide): ChessGameResult =
        ChessGameResult(ChessFinishReason.TIMEOUT, winner = loser.opposite, loser = loser)

    private fun ChessOutcome.toResult(sideToMove: ChessSide): ChessGameResult? = when (this) {
        ChessOutcome.ACTIVE,
        ChessOutcome.CHECK,
        -> null

        ChessOutcome.CHECKMATE ->
            ChessGameResult(
                ChessFinishReason.CHECKMATE,
                winner = sideToMove.opposite,
                loser = sideToMove,
            )

        ChessOutcome.STALEMATE -> ChessGameResult(ChessFinishReason.STALEMATE, winner = null)

        ChessOutcome.DRAW_INSUFFICIENT_MATERIAL ->
            ChessGameResult(ChessFinishReason.INSUFFICIENT_MATERIAL, winner = null)

        ChessOutcome.DRAW_THREEFOLD_REPETITION,
        ChessOutcome.DRAW_FIFTY_MOVE_RULE,
        ChessOutcome.DRAW_FIVEFOLD_REPETITION,
        ChessOutcome.DRAW_SEVENTY_FIVE_MOVE_RULE,
        -> ChessGameResult(ChessFinishReason.DRAW_CLAIMED, winner = null)
    }

    private fun isDirectConversation(contactKey: String): Boolean {
        val key = ContactKey(contactKey)
        return !key.isRetired && key.addressString.startsWith(NODE_ID_PREFIX)
    }

    private fun newGameId(dialect: ChessDialect): String {
        val length = if (dialect == ChessDialect.JENTASTIC_V1) JChessProtocol.GAME_ID_LENGTH else LEGACY_GAME_ID_LENGTH
        repeat(GAME_ID_ATTEMPTS) {
            val id = buildString { repeat(length) { append(HEX_CHARS.random()) } }
            if (!_games.value.containsKey(id) && !_invitations.value.containsKey(id)) return id
        }
        error("Could not allocate a chess game id")
    }

    private fun org.meshtastic.proto.ChannelSet.gamesChannelKey(): String? {
        val index =
            settings.indices.firstOrNull { index ->
                getChannel(index)?.name?.trim()?.equals(GAMES_CHANNEL_NAME, ignoreCase = true) == true
            } ?: return null
        return ContactKey.broadcast(index).value
    }

    private companion object {
        const val NODE_ID_PREFIX = "!"
        const val GAMES_CHANNEL_NAME = "Games"
        const val TURN_LIMIT_MILLIS = 5 * 60 * 1000L
        const val LEGACY_GAME_ID_LENGTH = 16
        const val GAME_ID_ATTEMPTS = 16
        val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}

private fun ChessOutcome.isTerminal(): Boolean = this != ChessOutcome.ACTIVE && this != ChessOutcome.CHECK

private fun Node.displayName(): String = user.long_name.ifBlank { user.short_name.ifBlank { user.id } }

/** The key a direct conversation uses: PKC when both nodes have keys, otherwise the node's channel. */
fun privateMessageContactKey(node: Node, ourNode: Node?): String {
    val channel = if (ourNode?.hasPKC == true && node.hasPKC) NodeAddress.PKC_CHANNEL_INDEX else node.channel
    return NodeAddress.ById(node.user.id).toContactKey(channel).value
}
