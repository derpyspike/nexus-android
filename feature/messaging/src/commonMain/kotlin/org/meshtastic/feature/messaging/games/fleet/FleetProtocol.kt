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

package org.meshtastic.feature.messaging.games.fleet

import kotlinx.serialization.Serializable

@Serializable
enum class FleetDialect {
    JENTASTIC_V1,
    LEGACY_V1,
}

@Serializable
enum class FleetTransport {
    DIRECT,
    GAMES_CHANNEL,
}

@Serializable
enum class FleetReaction {
    HIT,
    BRAVO,
    GG,
    NICE_MOVE,
}

sealed interface FleetCommand {
    val gameId: String

    data class Invite(override val gameId: String, val transport: FleetTransport, val targetNodeId: String? = null) :
        FleetCommand

    data class Accept(override val gameId: String) : FleetCommand

    data class Decline(override val gameId: String) : FleetCommand

    data class Resign(override val gameId: String) : FleetCommand

    data class Turn(override val gameId: String, val turn: Int, val result: FleetShotResult?, val attack: Int?) :
        FleetCommand

    data class Reaction(override val gameId: String, val sequence: Int, val reaction: FleetReaction) : FleetCommand
}

data class DecodedFleetCommand(val command: FleetCommand, val dialect: FleetDialect)

/**
 * Jentastic's battleship protocol, version 1.
 *
 * ```text
 * JFLEET/1 a1b2c3 invite dm
 * JFLEET/1 a1b2c3 turn 7 none C4
 * JFLEET/1 a1b2c3 turn 8 hit C4
 * JFLEET/1 a1b2c3 turn 9 win -
 * JFLEET/1 a1b2c3 react 2 gg
 * ```
 *
 * A turn carries the result of the previous shot and this turn's attack. `none` means there was no previous shot;
 * `miss`, `hit`, `sunk<len>` and `win` are the results. Cells are `A1`..`J10`. An incompatible change bumps [VERSION].
 */
object JFleetProtocol {
    const val VERSION = 1
    const val PREFIX = "JFLEET/$VERSION"
    const val GAME_ID_LENGTH = 6
    private const val MAX_PACKET_BYTES = 200

    fun encode(command: FleetCommand): String {
        require(command.gameId.isValidGameId()) { "Invalid game id" }
        val encoded =
            when (command) {
                is FleetCommand.Invite -> {
                    val transport = if (command.transport == FleetTransport.DIRECT) "dm" else "channel"
                    buildString {
                        append("$PREFIX ${command.gameId} invite $transport")
                        if (command.transport == FleetTransport.GAMES_CHANNEL) {
                            require(command.targetNodeId.isValidNodeId()) { "A channel invite needs a target node" }
                            append(" ${command.targetNodeId}")
                        }
                    }
                }

                is FleetCommand.Accept -> "$PREFIX ${command.gameId} accept"

                is FleetCommand.Decline -> "$PREFIX ${command.gameId} decline"

                is FleetCommand.Resign -> "$PREFIX ${command.gameId} resign"

                is FleetCommand.Turn -> {
                    require(command.turn > 0) { "A turn needs a positive number" }
                    require(command.result?.allShipsSunk != true || command.attack == null) {
                        "A winning turn has no attack"
                    }
                    require(command.attack != null || command.result?.allShipsSunk == true) {
                        "A turn needs an attack unless it reports a win"
                    }
                    val result = command.result.toJentasticCode()
                    val cell = command.attack?.let(::fleetCoordinate) ?: "-"
                    "$PREFIX ${command.gameId} turn ${command.turn} $result $cell"
                }

                is FleetCommand.Reaction -> {
                    require(command.sequence > 0) { "A reaction needs a positive sequence" }
                    "$PREFIX ${command.gameId} react ${command.sequence} ${command.reaction.jentasticCode}"
                }
            }
        require(encoded.length < MAX_PACKET_BYTES) { "Battleship command is too large for one packet" }
        return encoded
    }

    fun decode(message: String): FleetCommand? {
        val tokens = message.trim().split(' ').filter(String::isNotEmpty)
        if (tokens.size < MIN_FIELDS || tokens[0] != PREFIX) return null
        val gameId = tokens[1]
        if (!gameId.isValidGameId()) return null
        return when (tokens[2]) {
            "invite" -> decodeInvite(tokens, gameId)
            "accept" -> FleetCommand.Accept(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "decline" -> FleetCommand.Decline(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "resign" -> FleetCommand.Resign(gameId).takeIf { tokens.size == SIMPLE_FIELDS }
            "turn" -> decodeTurn(tokens, gameId)
            "react" -> decodeReaction(tokens, gameId)
            else -> null
        }
    }

    private fun decodeInvite(tokens: List<String>, gameId: String): FleetCommand? = when {
        tokens.size == INVITE_FIELDS && tokens[3] == "dm" -> FleetCommand.Invite(gameId, FleetTransport.DIRECT)

        tokens.size == CHANNEL_INVITE_FIELDS && tokens[3] == "channel" && tokens[4].isValidNodeId() ->
            FleetCommand.Invite(gameId, FleetTransport.GAMES_CHANNEL, tokens[4])

        else -> null
    }

    private fun decodeTurn(tokens: List<String>, gameId: String): FleetCommand? {
        if (tokens.size != TURN_FIELDS) return null
        val turn = tokens[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val result =
            parseJentasticResult(tokens[4]).getOrElse {
                return null
            }
        val attack = if (tokens[5] == "-") null else parseFleetCoordinate(tokens[5]) ?: return null
        if (result?.allShipsSunk == true && attack != null) return null
        if (attack == null && result?.allShipsSunk != true) return null
        return FleetCommand.Turn(gameId, turn, result, attack)
    }

    private fun decodeReaction(tokens: List<String>, gameId: String): FleetCommand? {
        if (tokens.size != REACTION_FIELDS) return null
        val sequence = tokens[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val reaction = FleetReaction.entries.firstOrNull { it.jentasticCode == tokens[4] } ?: return null
        return FleetCommand.Reaction(gameId, sequence, reaction)
    }

    private fun FleetShotResult?.toJentasticCode(): String = when {
        this == null -> "none"
        allShipsSunk -> "win"
        sunkShipLength != null -> "sunk$sunkShipLength"
        hit -> "hit"
        else -> "miss"
    }

    private fun parseJentasticResult(token: String): Result<FleetShotResult?> = runCatching {
        when {
            token == "none" -> null

            token == "miss" -> FleetShotResult(hit = false)

            token == "hit" -> FleetShotResult(hit = true)

            token == "win" -> FleetShotResult(hit = true, allShipsSunk = true)

            token.startsWith("sunk") ->
                FleetShotResult(
                    hit = true,
                    sunkShipLength = requireNotNull(token.drop(4).toIntOrNull()?.takeIf { it in FLEET_SHIP_LENGTHS }),
                )

            else -> error("Unknown result code")
        }
    }

    internal fun String.isValidGameId(): Boolean = length == GAME_ID_LENGTH && all { it in '0'..'9' || it in 'a'..'f' }

    private fun String?.isValidNodeId(): Boolean = this != null && NODE_ID_REGEX.matches(this)

    private const val MIN_FIELDS = 3
    private const val SIMPLE_FIELDS = 3
    private const val INVITE_FIELDS = 4
    private const val CHANNEL_INVITE_FIELDS = 5
    private const val TURN_FIELDS = 6
    private const val REACTION_FIELDS = 5
    private val NODE_ID_REGEX = Regex("^![0-9a-fA-F]{8}$")
}

/** The original `FLEET/1|...` protocol from mvisions/Meshtastic-Android; direct messages only. */
object LegacyFleetProtocol {
    const val PREFIX = "FLEET/1"
    private const val MIN_GAME_ID_LENGTH = 8
    private const val MAX_GAME_ID_LENGTH = 32
    private const val SIMPLE_FIELDS = 3
    private const val TURN_FIELDS = 6
    private const val REACTION_FIELDS = 5

    fun encode(command: FleetCommand): String {
        require(command.gameId.isValidLegacyGameId()) { "Invalid legacy game id" }
        return when (command) {
            is FleetCommand.Invite -> {
                require(command.transport == FleetTransport.DIRECT) { "Legacy battleship has no channel target" }
                "$PREFIX|I|${command.gameId}"
            }

            is FleetCommand.Accept -> "$PREFIX|A|${command.gameId}"

            is FleetCommand.Decline -> "$PREFIX|D|${command.gameId}"

            is FleetCommand.Resign -> "$PREFIX|R|${command.gameId}"

            is FleetCommand.Turn -> {
                require(command.turn > 0) { "A turn needs a positive number" }
                require(command.result?.allShipsSunk != true || command.attack == null) {
                    "A winning turn has no attack"
                }
                require(command.attack != null || command.result?.allShipsSunk == true) {
                    "A turn needs an attack unless it reports a win"
                }
                "$PREFIX|T|${command.gameId}|${command.turn}|${command.result.toLegacyCode()}|${command.attack ?: "-"}"
            }

            is FleetCommand.Reaction -> {
                require(command.sequence > 0) { "A reaction needs a positive sequence" }
                "$PREFIX|E|${command.gameId}|${command.sequence}|${command.reaction.name}"
            }
        }
    }

    fun decode(message: String): FleetCommand? {
        val fields = message.split('|')
        if (fields.size < SIMPLE_FIELDS || fields[0] != PREFIX) return null
        val gameId = fields[2]
        if (!gameId.isValidLegacyGameId()) return null
        return when (fields[1]) {
            "I" -> FleetCommand.Invite(gameId, FleetTransport.DIRECT).takeIf { fields.size == SIMPLE_FIELDS }
            "A" -> FleetCommand.Accept(gameId).takeIf { fields.size == SIMPLE_FIELDS }
            "D" -> FleetCommand.Decline(gameId).takeIf { fields.size == SIMPLE_FIELDS }
            "R" -> FleetCommand.Resign(gameId).takeIf { fields.size == SIMPLE_FIELDS }
            "T" -> decodeTurn(fields, gameId)
            "E" -> decodeReaction(fields, gameId)
            else -> null
        }
    }

    private fun decodeTurn(fields: List<String>, gameId: String): FleetCommand? {
        if (fields.size != TURN_FIELDS) return null
        val turn = fields[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val result =
            parseLegacyResult(fields[4]).getOrElse {
                return null
            }
        val attack = if (fields[5] == "-") null else fields[5].toIntOrNull()?.takeIf { it in 0 until FLEET_BOARD_CELLS }
        if (result?.allShipsSunk == true && attack != null) return null
        if (attack == null && result?.allShipsSunk != true) return null
        return FleetCommand.Turn(gameId, turn, result, attack)
    }

    private fun decodeReaction(fields: List<String>, gameId: String): FleetCommand? {
        if (fields.size != REACTION_FIELDS) return null
        val sequence = fields[3].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val reaction = FleetReaction.entries.firstOrNull { it.name == fields[4] } ?: return null
        return FleetCommand.Reaction(gameId, sequence, reaction)
    }

    private fun FleetShotResult?.toLegacyCode(): String = when {
        this == null -> "-"
        allShipsSunk -> sunkShipLength?.let { "W$it" } ?: "W"
        sunkShipLength != null -> "S$sunkShipLength"
        hit -> "H"
        else -> "M"
    }

    private fun parseLegacyResult(token: String): Result<FleetShotResult?> = runCatching {
        when {
            token == "-" -> null

            token == "M" -> FleetShotResult(hit = false)

            token == "H" -> FleetShotResult(hit = true)

            token == "W" -> FleetShotResult(hit = true, allShipsSunk = true)

            token.startsWith("W") ->
                FleetShotResult(
                    hit = true,
                    sunkShipLength = requireNotNull(token.drop(1).toIntOrNull()?.takeIf { it in FLEET_SHIP_LENGTHS }),
                    allShipsSunk = true,
                )

            token.startsWith("S") ->
                FleetShotResult(
                    hit = true,
                    sunkShipLength = requireNotNull(token.drop(1).toIntOrNull()?.takeIf { it in FLEET_SHIP_LENGTHS }),
                )

            else -> error("Unknown result code")
        }
    }

    internal fun String.isValidLegacyGameId(): Boolean =
        length in MIN_GAME_ID_LENGTH..MAX_GAME_ID_LENGTH && all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}

object FleetProtocol {
    fun decode(message: String): DecodedFleetCommand? {
        JFleetProtocol.decode(message)?.let {
            return DecodedFleetCommand(it, FleetDialect.JENTASTIC_V1)
        }
        LegacyFleetProtocol.decode(message)?.let {
            return DecodedFleetCommand(it, FleetDialect.LEGACY_V1)
        }
        return null
    }

    fun encode(command: FleetCommand, dialect: FleetDialect): String = when (dialect) {
        FleetDialect.JENTASTIC_V1 -> JFleetProtocol.encode(command)
        FleetDialect.LEGACY_V1 -> LegacyFleetProtocol.encode(command)
    }
}

/** Parses `A1`..`J10` into a board cell, or null. */
fun parseFleetCoordinate(value: String): Int? {
    if (value.length !in 2..3) return null
    val column = value[0].uppercaseChar() - 'A'
    val row = value.drop(1).toIntOrNull()?.minus(1) ?: return null
    if (column !in 0 until FLEET_BOARD_SIZE || row !in 0 until FLEET_BOARD_SIZE) return null
    return row * FLEET_BOARD_SIZE + column
}

/** Formats a board cell as `A1`..`J10`. */
fun fleetCoordinate(cell: Int): String {
    require(cell in 0 until FLEET_BOARD_CELLS)
    val column = 'A' + cell % FLEET_BOARD_SIZE
    val row = cell / FLEET_BOARD_SIZE + 1
    return "$column$row"
}

private val FleetReaction.jentasticCode: String
    get() =
        when (this) {
            FleetReaction.HIT -> "hit"
            FleetReaction.BRAVO -> "bravo"
            FleetReaction.GG -> "gg"
            FleetReaction.NICE_MOVE -> "nice"
        }
