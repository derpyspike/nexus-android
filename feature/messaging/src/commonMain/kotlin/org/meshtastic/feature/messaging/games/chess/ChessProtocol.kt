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
@file:Suppress("MagicNumber", "ReturnCount")

package org.meshtastic.feature.messaging.games.chess

/** Which wire dialect a game uses. Received commands of either dialect are always understood. */
enum class ChessDialect {
    /** Compact space-separated Jentastic protocol; human readable and batch-capable. */
    JENTASTIC_V1,

    /** The original `CHESS/1` protocol from mvisions/Meshtastic-Android, for interoperability. */
    LEGACY_V1,
}

/** Where a game's commands travel. DM is private; the Games channel is visible to every channel member. */
enum class ChessTransport {
    DIRECT,
    GAMES_CHANNEL,
}

enum class ClaimableDraw {
    THREEFOLD_REPETITION,
    FIFTY_MOVE_RULE,
}

/** One command in either dialect. */
sealed interface ChessCommand {
    val gameId: String

    data class Invite(
        override val gameId: String,
        val transport: ChessTransport,
        /** Required for [ChessTransport.GAMES_CHANNEL]; ignored for a direct invitation. */
        val targetNodeId: String? = null,
    ) : ChessCommand

    data class Accept(override val gameId: String) : ChessCommand

    data class Decline(override val gameId: String) : ChessCommand

    data class Move(override val gameId: String, val ply: Int, val move: ChessMove) : ChessCommand

    /** Several consecutive moves in one message, for catching up after loss; Jentastic dialect only. */
    data class Moves(override val gameId: String, val startPly: Int, val moves: List<ChessMove>) : ChessCommand

    data class Resign(override val gameId: String) : ChessCommand

    data class DrawOffer(override val gameId: String) : ChessCommand

    data class DrawAccept(override val gameId: String) : ChessCommand

    data class DrawDecline(override val gameId: String) : ChessCommand

    data class DrawClaim(override val gameId: String, val outcome: ClaimableDraw) : ChessCommand

    data class Timeout(override val gameId: String, val ply: Int, val loser: ChessSide) : ChessCommand
}

data class DecodedChessCommand(val command: ChessCommand, val dialect: ChessDialect)

/**
 * The Jentastic chess protocol, version 1.
 *
 * ```text
 * JCHESS/1 <gameId> invite dm
 * JCHESS/1 <gameId> invite channel !a1b2c3d4
 * JCHESS/1 <gameId> move 1 e2e4
 * JCHESS/1 <gameId> moves 12 e2e4 e7e5 g1f3
 * ```
 *
 * Compared with `CHESS/1` it uses spaces instead of pipes, a 6-hex game id instead of 16, readable command words, and
 * can carry a run of moves in one message. A protocol change increments [VERSION] in the prefix; receivers only accept
 * the version they implement.
 */
object JChessProtocol {
    const val VERSION = 1
    const val PREFIX = "JCHESS/$VERSION"
    const val GAME_ID_LENGTH = 6
    const val MAX_BATCH_MOVES = 12
    private const val MAX_PACKET_BYTES = 200

    fun encode(command: ChessCommand): String {
        require(command.gameId.isValidGameId()) { "Invalid game id" }
        val encoded =
            when (command) {
                is ChessCommand.Invite -> {
                    val transport = if (command.transport == ChessTransport.DIRECT) "dm" else "channel"
                    buildString {
                        append("$PREFIX ${command.gameId} invite $transport")
                        if (command.transport == ChessTransport.GAMES_CHANNEL) {
                            require(command.targetNodeId.isValidNodeId()) { "A channel invite needs a target node" }
                            append(" ${command.targetNodeId}")
                        }
                    }
                }

                is ChessCommand.Accept -> "$PREFIX ${command.gameId} accept"

                is ChessCommand.Decline -> "$PREFIX ${command.gameId} decline"

                is ChessCommand.Move -> {
                    require(command.ply > 0) { "A move needs a positive ply" }
                    "$PREFIX ${command.gameId} move ${command.ply} ${command.move.toUci()}"
                }

                is ChessCommand.Moves -> {
                    require(command.startPly > 0) { "A move run needs a positive starting ply" }
                    require(command.moves.isNotEmpty() && command.moves.size <= MAX_BATCH_MOVES) {
                        "A move run carries 1..$MAX_BATCH_MOVES moves"
                    }
                    "$PREFIX ${command.gameId} moves ${command.startPly} " +
                        command.moves.joinToString(" ") { it.toUci() }
                }

                is ChessCommand.Resign -> "$PREFIX ${command.gameId} resign"

                is ChessCommand.DrawOffer -> "$PREFIX ${command.gameId} offer-draw"

                is ChessCommand.DrawAccept -> "$PREFIX ${command.gameId} accept-draw"

                is ChessCommand.DrawDecline -> "$PREFIX ${command.gameId} decline-draw"

                is ChessCommand.DrawClaim ->
                    "$PREFIX ${command.gameId} claim " +
                        if (command.outcome == ClaimableDraw.THREEFOLD_REPETITION) "threefold" else "fifty"

                is ChessCommand.Timeout -> {
                    require(command.ply >= 0) { "A timeout needs a non-negative ply" }
                    "$PREFIX ${command.gameId} timeout ${command.ply} ${command.loser.wireCode}"
                }
            }
        require(encoded.length < MAX_PACKET_BYTES) { "Chess command is too large for one packet" }
        return encoded
    }

    @Suppress("ReturnCount")
    fun decode(message: String): ChessCommand? {
        val tokens = message.trim().split(WHITESPACE).filter(String::isNotEmpty)
        if (tokens.size < MIN_FIELDS || tokens[0] != PREFIX) return null
        val gameId = tokens[1]
        if (!gameId.isValidGameId()) return null
        return when (tokens[2]) {
            "invite" -> decodeInvite(tokens, gameId)
            "accept" -> ChessCommand.Accept(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "decline" -> ChessCommand.Decline(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "move" -> decodeMove(tokens, gameId)
            "moves" -> decodeMoves(tokens, gameId)
            "resign" -> ChessCommand.Resign(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "offer-draw" -> ChessCommand.DrawOffer(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "accept-draw" -> ChessCommand.DrawAccept(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "decline-draw" -> ChessCommand.DrawDecline(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "claim" -> decodeClaim(tokens, gameId)
            "timeout" -> decodeTimeout(tokens, gameId)
            else -> null
        }
    }

    private fun decodeInvite(tokens: List<String>, gameId: String): ChessCommand? = when {
        tokens.size == INVITE_FIELDS && tokens[3] == "dm" -> ChessCommand.Invite(gameId, ChessTransport.DIRECT)

        tokens.size == CHANNEL_INVITE_FIELDS && tokens[3] == "channel" && tokens[4].isValidNodeId() ->
            ChessCommand.Invite(gameId, ChessTransport.GAMES_CHANNEL, tokens[4])

        else -> null
    }

    private fun decodeMove(tokens: List<String>, gameId: String): ChessCommand? {
        if (tokens.size != MOVE_FIELDS) return null
        val ply = tokens[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val move = ChessMove.fromUci(tokens[4]) ?: return null
        return ChessCommand.Move(gameId, ply, move)
    }

    private fun decodeMoves(tokens: List<String>, gameId: String): ChessCommand? {
        if (tokens.size !in MOVE_RUN_FIELDS..(MOVE_RUN_FIELDS + MAX_BATCH_MOVES - 1)) return null
        val startPly = tokens[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val moves = tokens.drop(MOVE_RUN_FIRST_IDX).map { ChessMove.fromUci(it) ?: return null }
        if (moves.isEmpty() || moves.size > MAX_BATCH_MOVES) return null
        return ChessCommand.Moves(gameId, startPly, moves)
    }

    private fun decodeClaim(tokens: List<String>, gameId: String): ChessCommand? {
        if (tokens.size != CLAIM_FIELDS) return null
        val outcome =
            when (tokens[3]) {
                "threefold" -> ClaimableDraw.THREEFOLD_REPETITION
                "fifty" -> ClaimableDraw.FIFTY_MOVE_RULE
                else -> return null
            }
        return ChessCommand.DrawClaim(gameId, outcome)
    }

    private fun decodeTimeout(tokens: List<String>, gameId: String): ChessCommand? {
        if (tokens.size != TIMEOUT_FIELDS) return null
        val ply = tokens[3].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val loser = parseChessSide(tokens[4]) ?: return null
        return ChessCommand.Timeout(gameId, ply, loser)
    }

    internal fun String.isValidGameId(): Boolean = length == GAME_ID_LENGTH && all { it in '0'..'9' || it in 'a'..'f' }

    private fun String?.isValidNodeId(): Boolean = this != null && NODE_ID_REGEX.matches(this)

    private const val MIN_FIELDS = 3
    private const val SIMPLE_FIELDS = 3
    private const val INVITE_FIELDS = 4
    private const val CHANNEL_INVITE_FIELDS = 5
    private const val MOVE_FIELDS = 5
    private const val MOVE_RUN_FIELDS = 5
    private const val MOVE_RUN_FIRST_IDX = 4
    private const val CLAIM_FIELDS = 4
    private const val TIMEOUT_FIELDS = 5
    private const val WHITESPACE = ' '
    private val NODE_ID_REGEX = Regex("^![0-9a-fA-F]{8}$")
}

/**
 * The original `CHESS/1|...` protocol from mvisions/Meshtastic-Android. Kept verbatim for interoperability; it has no
 * channel target and no move batching.
 */
object LegacyChessProtocol {
    const val PREFIX = "CHESS/1"
    private const val DELIMITER = "|"
    private const val MIN_GAME_ID_LENGTH = 8
    private const val MAX_GAME_ID_LENGTH = 32

    fun encode(command: ChessCommand): String {
        require(command.gameId.isValidLegacyGameId()) { "Invalid legacy game id" }
        return when (command) {
            is ChessCommand.Invite -> {
                require(command.transport == ChessTransport.DIRECT) { "Legacy chess has no channel target" }
                "$PREFIX|I|${command.gameId}"
            }

            is ChessCommand.Accept -> "$PREFIX|A|${command.gameId}"

            is ChessCommand.Decline -> "$PREFIX|D|${command.gameId}"

            is ChessCommand.Move -> {
                require(command.ply > 0) { "A move needs a positive ply" }
                "$PREFIX|M|${command.gameId}|${command.ply}|${command.move.toUci()}"
            }

            is ChessCommand.Moves -> {
                require(command.moves.size == 1) { "Legacy chess sends one move per message" }
                encode(ChessCommand.Move(command.gameId, command.startPly, command.moves.single()))
            }

            is ChessCommand.Resign -> "$PREFIX|R|${command.gameId}"

            is ChessCommand.DrawOffer -> "$PREFIX|O|${command.gameId}"

            is ChessCommand.DrawAccept -> "$PREFIX|Y|${command.gameId}"

            is ChessCommand.DrawDecline -> "$PREFIX|N|${command.gameId}"

            is ChessCommand.DrawClaim ->
                "$PREFIX|C|${command.gameId}|" +
                    if (command.outcome == ClaimableDraw.THREEFOLD_REPETITION) "3" else "50"

            is ChessCommand.Timeout -> "$PREFIX|T|${command.gameId}|${command.ply}|${command.loser.wireCode}"
        }
    }

    @Suppress("ReturnCount")
    fun decode(message: String): ChessCommand? {
        if (!message.startsWith("$PREFIX|")) return null
        val parts = message.split(DELIMITER)
        if (parts.size < MIN_COMMAND_FIELDS || parts[VERSION_FIELD] != PREFIX) return null
        val gameId = parts[GAME_ID_FIELD].takeIf { it.isValidLegacyGameId() } ?: return null
        return when (parts[COMMAND_TYPE_FIELD]) {
            "I" -> ChessCommand.Invite(gameId, ChessTransport.DIRECT).takeIf { parts.size == SIMPLE_COMMAND_FIELDS }
            "A" -> ChessCommand.Accept(gameId).takeIf { parts.size == SIMPLE_COMMAND_FIELDS }
            "D" -> ChessCommand.Decline(gameId).takeIf { parts.size == SIMPLE_COMMAND_FIELDS }
            "M" -> decodeMove(parts, gameId)
            "R" -> ChessCommand.Resign(gameId).takeIf { parts.size == SIMPLE_COMMAND_FIELDS }
            "O" -> ChessCommand.DrawOffer(gameId).takeIf { parts.size == SIMPLE_COMMAND_FIELDS }
            "Y" -> ChessCommand.DrawAccept(gameId).takeIf { parts.size == SIMPLE_COMMAND_FIELDS }
            "N" -> ChessCommand.DrawDecline(gameId).takeIf { parts.size == SIMPLE_COMMAND_FIELDS }
            "C" -> decodeClaim(parts, gameId)
            "T" -> decodeTimeout(parts, gameId)
            else -> null
        }
    }

    private fun decodeMove(parts: List<String>, gameId: String): ChessCommand? {
        if (parts.size != MOVE_COMMAND_FIELDS) return null
        val ply = parts[PLY_FIELD].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val move = ChessMove.fromUci(parts[MOVE_FIELD]) ?: return null
        return ChessCommand.Move(gameId, ply, move)
    }

    private fun decodeClaim(parts: List<String>, gameId: String): ChessCommand? {
        if (parts.size != CLAIM_COMMAND_FIELDS) return null
        val outcome =
            when (parts[PLY_FIELD]) {
                "3" -> ClaimableDraw.THREEFOLD_REPETITION
                "50" -> ClaimableDraw.FIFTY_MOVE_RULE
                else -> return null
            }
        return ChessCommand.DrawClaim(gameId, outcome)
    }

    private fun decodeTimeout(parts: List<String>, gameId: String): ChessCommand? {
        if (parts.size != TIMEOUT_COMMAND_FIELDS) return null
        val ply = parts[PLY_FIELD].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val loser = parseChessSide(parts[MOVE_FIELD]) ?: return null
        return ChessCommand.Timeout(gameId, ply, loser)
    }

    internal fun String.isValidLegacyGameId(): Boolean =
        length in MIN_GAME_ID_LENGTH..MAX_GAME_ID_LENGTH && all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private const val MIN_COMMAND_FIELDS = 3
    private const val SIMPLE_COMMAND_FIELDS = 3
    private const val MOVE_COMMAND_FIELDS = 5
    private const val CLAIM_COMMAND_FIELDS = 4
    private const val TIMEOUT_COMMAND_FIELDS = 5
    private const val VERSION_FIELD = 0
    private const val COMMAND_TYPE_FIELD = 1
    private const val GAME_ID_FIELD = 2
    private const val PLY_FIELD = 3
    private const val MOVE_FIELD = 4
}

/** Decodes either dialect, trying the Jentastic protocol first. */
object ChessProtocol {
    fun decode(message: String): DecodedChessCommand? {
        JChessProtocol.decode(message)?.let {
            return DecodedChessCommand(it, ChessDialect.JENTASTIC_V1)
        }
        LegacyChessProtocol.decode(message)?.let {
            return DecodedChessCommand(it, ChessDialect.LEGACY_V1)
        }
        return null
    }

    fun encode(command: ChessCommand, dialect: ChessDialect): String = when (dialect) {
        ChessDialect.JENTASTIC_V1 -> JChessProtocol.encode(command)
        ChessDialect.LEGACY_V1 -> LegacyChessProtocol.encode(command)
    }
}

private val ChessSide.wireCode: String
    get() = if (this == ChessSide.WHITE) "w" else "b"

private fun parseChessSide(code: String): ChessSide? = when (code) {
    "w" -> ChessSide.WHITE
    "b" -> ChessSide.BLACK
    else -> null
}
