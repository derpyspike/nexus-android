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

package org.meshtastic.feature.messaging.games.mines

import kotlinx.serialization.Serializable

@Serializable
enum class MinesDialect {
    /** Compact space-separated Jentastic protocol with board coordinates. */
    JENTASTIC_V1,

    /** The original `MINES/1` protocol from mvisions/Meshtastic-Android. */
    LEGACY_V1,
}

@Serializable
enum class MinesTransport {
    DIRECT,
    GAMES_CHANNEL,
}

sealed interface MinesCommand {
    val gameId: String

    data class Invite(
        override val gameId: String,
        val transport: MinesTransport,
        /** Required for [MinesTransport.GAMES_CHANNEL]; ignored for a direct invitation. */
        val targetNodeId: String? = null,
    ) : MinesCommand

    data class Accept(override val gameId: String) : MinesCommand

    data class Decline(override val gameId: String) : MinesCommand

    data class Resign(override val gameId: String) : MinesCommand

    /** Guest asks for reveals after [turn], the guest's last applied match turn (zero before any reveal). */
    data class Sync(override val gameId: String, val turn: Int) : MinesCommand

    data class Move(override val gameId: String, val turn: Int, val cell: Int) : MinesCommand

    data class Reveal(override val gameId: String, val turn: Int, val cell: Int, val value: Int) : MinesCommand
}

data class DecodedMinesCommand(val command: MinesCommand, val dialect: MinesDialect)

/**
 * Jentastic's minesweeper protocol, version 1.
 *
 * ```text
 * JMINES/1 a1b2c3 invite dm
 * JMINES/1 a1b2c3 invite channel !d4e5f6a7
 * JMINES/1 a1b2c3 move 3 C4
 * JMINES/1 a1b2c3 reveal 3 C4 2
 * JMINES/1 a1b2c3 reveal 3 C4 mine
 * ```
 *
 * Board coordinates are column A-F and row 1-6, which keeps the wire text readable. An incompatible change bumps
 * [VERSION]; receivers only accept the version they implement.
 */
object JMinesProtocol {
    const val VERSION = 1
    const val PREFIX = "JMINES/$VERSION"
    const val GAME_ID_LENGTH = 6
    private const val MAX_PACKET_BYTES = 200

    fun encode(command: MinesCommand): String {
        require(command.gameId.isValidGameId()) { "Invalid game id" }
        val encoded =
            when (command) {
                is MinesCommand.Invite -> {
                    val transport = if (command.transport == MinesTransport.DIRECT) "dm" else "channel"
                    buildString {
                        append("$PREFIX ${command.gameId} invite $transport")
                        if (command.transport == MinesTransport.GAMES_CHANNEL) {
                            require(command.targetNodeId.isValidNodeId()) { "A channel invite needs a target node" }
                            append(" ${command.targetNodeId}")
                        }
                    }
                }

                is MinesCommand.Accept -> "$PREFIX ${command.gameId} accept"

                is MinesCommand.Decline -> "$PREFIX ${command.gameId} decline"

                is MinesCommand.Resign -> "$PREFIX ${command.gameId} resign"

                is MinesCommand.Sync -> {
                    require(command.turn in 0..MINES_CELLS) { "Sync turn is out of range" }
                    "$PREFIX ${command.gameId} sync ${command.turn}"
                }

                is MinesCommand.Move -> {
                    require(command.turn in 1..MINES_CELLS) { "Move turn is out of range" }
                    require(command.cell in 0 until MINES_CELLS) { "Move cell is out of range" }
                    "$PREFIX ${command.gameId} move ${command.turn} ${minesCoordinate(command.cell)}"
                }

                is MinesCommand.Reveal -> {
                    require(command.turn in 1..MINES_CELLS) { "Reveal turn is out of range" }
                    require(command.cell in 0 until MINES_CELLS) { "Reveal cell is out of range" }
                    require(command.value in MINED_CELL_VALUE..MAX_ADJACENT_MINES) { "Reveal value is out of range" }
                    val value = if (command.value == MINED_CELL_VALUE) "mine" else command.value.toString()
                    "$PREFIX ${command.gameId} reveal ${command.turn} ${minesCoordinate(command.cell)} $value"
                }
            }
        require(encoded.length < MAX_PACKET_BYTES) { "Minesweeper command is too large for one packet" }
        return encoded
    }

    fun decode(message: String): MinesCommand? {
        val tokens = message.trim().split(' ').filter(String::isNotEmpty)
        if (tokens.size < MIN_FIELDS || tokens[0] != PREFIX) return null
        val gameId = tokens[1]
        if (!gameId.isValidGameId()) return null
        return when (tokens[2]) {
            "invite" -> decodeInvite(tokens, gameId)
            "accept" -> MinesCommand.Accept(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "decline" -> MinesCommand.Decline(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "resign" -> MinesCommand.Resign(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "sync" -> decodeSync(tokens, gameId)
            "move" -> decodeMove(tokens, gameId)
            "reveal" -> decodeReveal(tokens, gameId)
            else -> null
        }
    }

    private fun decodeInvite(tokens: List<String>, gameId: String): MinesCommand? = when {
        tokens.size == INVITE_FIELDS && tokens[3] == "dm" -> MinesCommand.Invite(gameId, MinesTransport.DIRECT)

        tokens.size == CHANNEL_INVITE_FIELDS && tokens[3] == "channel" && tokens[4].isValidNodeId() ->
            MinesCommand.Invite(gameId, MinesTransport.GAMES_CHANNEL, tokens[4])

        else -> null
    }

    private fun decodeSync(tokens: List<String>, gameId: String): MinesCommand? {
        if (tokens.size != SYNC_FIELDS) return null
        val turn = tokens[3].toIntOrNull()?.takeIf { it in 0..MINES_CELLS } ?: return null
        return MinesCommand.Sync(gameId, turn)
    }

    private fun decodeMove(tokens: List<String>, gameId: String): MinesCommand? {
        if (tokens.size != MOVE_FIELDS) return null
        val turn = tokens[3].toIntOrNull()?.takeIf { it in 1..MINES_CELLS } ?: return null
        val cell = parseMinesCoordinate(tokens[4]) ?: return null
        return MinesCommand.Move(gameId, turn, cell)
    }

    private fun decodeReveal(tokens: List<String>, gameId: String): MinesCommand? {
        if (tokens.size != REVEAL_FIELDS) return null
        val turn = tokens[3].toIntOrNull()?.takeIf { it in 1..MINES_CELLS } ?: return null
        val cell = parseMinesCoordinate(tokens[4]) ?: return null
        val value =
            if (tokens[5] == "mine") {
                MINED_CELL_VALUE
            } else {
                tokens[5].toIntOrNull()?.takeIf { it in 0..MAX_ADJACENT_MINES } ?: return null
            }
        return MinesCommand.Reveal(gameId, turn, cell, value)
    }

    internal fun String.isValidGameId(): Boolean = length == GAME_ID_LENGTH && all { it in '0'..'9' || it in 'a'..'f' }

    private fun String?.isValidNodeId(): Boolean = this != null && NODE_ID_REGEX.matches(this)

    private const val MIN_FIELDS = 3
    private const val SIMPLE_FIELDS = 3
    private const val INVITE_FIELDS = 4
    private const val CHANNEL_INVITE_FIELDS = 5
    private const val SYNC_FIELDS = 4
    private const val MOVE_FIELDS = 5
    private const val REVEAL_FIELDS = 6
    private val NODE_ID_REGEX = Regex("^![0-9a-fA-F]{8}$")
}

/** The original `MINES/1|...` protocol; direct messages only. */
object LegacyMinesProtocol {
    const val PREFIX = "MINES/1"
    private const val MIN_GAME_ID_LENGTH = 8
    private const val MAX_GAME_ID_LENGTH = 32
    private const val SIMPLE_FIELDS = 3
    private const val SYNC_FIELDS = 4
    private const val MOVE_FIELDS = 5
    private const val REVEAL_FIELDS = 6

    fun encode(command: MinesCommand): String {
        require(command.gameId.isValidLegacyGameId()) { "Invalid legacy game id" }
        return when (command) {
            is MinesCommand.Invite -> {
                require(command.transport == MinesTransport.DIRECT) { "Legacy minesweeper has no channel target" }
                "$PREFIX|I|${command.gameId}"
            }

            is MinesCommand.Accept -> "$PREFIX|A|${command.gameId}"

            is MinesCommand.Decline -> "$PREFIX|D|${command.gameId}"

            is MinesCommand.Resign -> "$PREFIX|R|${command.gameId}"

            is MinesCommand.Sync -> {
                require(command.turn in 0..MINES_CELLS) { "Sync turn is out of range" }
                "$PREFIX|S|${command.gameId}|${command.turn}"
            }

            is MinesCommand.Move -> {
                require(command.turn in 1..MINES_CELLS && command.cell in 0 until MINES_CELLS)
                "$PREFIX|M|${command.gameId}|${command.turn}|${command.cell}"
            }

            is MinesCommand.Reveal -> {
                require(
                    command.turn in 1..MINES_CELLS &&
                        command.cell in 0 until MINES_CELLS &&
                        command.value in MINED_CELL_VALUE..MAX_ADJACENT_MINES,
                )
                "$PREFIX|V|${command.gameId}|${command.turn}|${command.cell}|${command.value}"
            }
        }
    }

    @Suppress("ReturnCount")
    fun decode(message: String): MinesCommand? {
        if (!message.startsWith("$PREFIX|") || message.length >= MAX_PACKET_BYTES) return null
        if (!message.all { it.code <= ASCII_MAX }) return null
        val fields = message.split('|')
        if (fields.size < SIMPLE_FIELDS || fields[0] != PREFIX) return null
        val gameId = fields[2]
        if (!gameId.isValidLegacyGameId()) return null
        return when (fields[1]) {
            "I" -> MinesCommand.Invite(gameId, MinesTransport.DIRECT).takeIf { fields.size == SIMPLE_FIELDS }
            "A" -> MinesCommand.Accept(gameId).takeIf { fields.size == SIMPLE_FIELDS }
            "D" -> MinesCommand.Decline(gameId).takeIf { fields.size == SIMPLE_FIELDS }
            "R" -> MinesCommand.Resign(gameId).takeIf { fields.size == SIMPLE_FIELDS }
            "S" -> decodeSync(fields, gameId)
            "M" -> decodeMove(fields, gameId)
            "V" -> decodeReveal(fields, gameId)
            else -> null
        }
    }

    private fun decodeSync(fields: List<String>, gameId: String): MinesCommand? {
        if (fields.size != SYNC_FIELDS) return null
        val turn = fields[3].toIntOrNull()?.takeIf { it in 0..MINES_CELLS } ?: return null
        return MinesCommand.Sync(gameId, turn)
    }

    private fun decodeMove(fields: List<String>, gameId: String): MinesCommand? {
        if (fields.size != MOVE_FIELDS) return null
        val turn = fields[3].toIntOrNull()?.takeIf { it in 1..MINES_CELLS } ?: return null
        val cell = fields[4].toIntOrNull()?.takeIf { it in 0 until MINES_CELLS } ?: return null
        return MinesCommand.Move(gameId, turn, cell)
    }

    private fun decodeReveal(fields: List<String>, gameId: String): MinesCommand? {
        if (fields.size != REVEAL_FIELDS) return null
        val turn = fields[3].toIntOrNull()?.takeIf { it in 1..MINES_CELLS } ?: return null
        val cell = fields[4].toIntOrNull()?.takeIf { it in 0 until MINES_CELLS } ?: return null
        val value = fields[5].toIntOrNull()?.takeIf { it in MINED_CELL_VALUE..MAX_ADJACENT_MINES } ?: return null
        return MinesCommand.Reveal(gameId, turn, cell, value)
    }

    internal fun String.isValidLegacyGameId(): Boolean =
        length in MIN_GAME_ID_LENGTH..MAX_GAME_ID_LENGTH && all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private const val MAX_PACKET_BYTES = 200
    private const val ASCII_MAX = 0x7f
}

object MinesProtocol {
    fun decode(message: String): DecodedMinesCommand? {
        JMinesProtocol.decode(message)?.let {
            return DecodedMinesCommand(it, MinesDialect.JENTASTIC_V1)
        }
        LegacyMinesProtocol.decode(message)?.let {
            return DecodedMinesCommand(it, MinesDialect.LEGACY_V1)
        }
        return null
    }

    fun encode(command: MinesCommand, dialect: MinesDialect): String = when (dialect) {
        MinesDialect.JENTASTIC_V1 -> JMinesProtocol.encode(command)
        MinesDialect.LEGACY_V1 -> LegacyMinesProtocol.encode(command)
    }
}

private const val MINED_CELL_VALUE = -1
private const val MAX_ADJACENT_MINES = 8

/** Parses `A1`..`F6` into a board cell, or null. */
fun parseMinesCoordinate(value: String): Int? {
    if (value.length != 2) return null
    val column = value[0].uppercaseChar() - 'A'
    val row = value[1] - '1'
    if (column !in 0 until MINES_SIZE || row !in 0 until MINES_SIZE) return null
    return row * MINES_SIZE + column
}
