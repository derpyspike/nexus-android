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
@file:Suppress("MagicNumber")

package org.meshtastic.feature.messaging.games.chess

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.chess
import org.meshtastic.core.resources.chess_accept_draw
import org.meshtastic.core.resources.chess_black
import org.meshtastic.core.resources.chess_check
import org.meshtastic.core.resources.chess_checkmate
import org.meshtastic.core.resources.chess_claim_fifty
import org.meshtastic.core.resources.chess_claim_threefold
import org.meshtastic.core.resources.chess_decline_draw
import org.meshtastic.core.resources.chess_declined
import org.meshtastic.core.resources.chess_draw
import org.meshtastic.core.resources.chess_draw_agreed
import org.meshtastic.core.resources.chess_draw_claimed
import org.meshtastic.core.resources.chess_game_not_found
import org.meshtastic.core.resources.chess_insufficient_material
import org.meshtastic.core.resources.chess_offer_draw
import org.meshtastic.core.resources.chess_opponent_turn
import org.meshtastic.core.resources.chess_resign
import org.meshtastic.core.resources.chess_resigned
import org.meshtastic.core.resources.chess_result
import org.meshtastic.core.resources.chess_stalemate
import org.meshtastic.core.resources.chess_timeout
import org.meshtastic.core.resources.chess_waiting
import org.meshtastic.core.resources.chess_white
import org.meshtastic.core.resources.chess_you_lose
import org.meshtastic.core.resources.chess_you_win
import org.meshtastic.core.resources.chess_your_turn
import org.meshtastic.core.ui.component.EmptyState
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.Groups
import org.meshtastic.core.ui.icon.MeshtasticIcons

private val LIGHT_SQUARE = Color(0xFFF0D9B5)
private val DARK_SQUARE = Color(0xFFB58863)
private val LEGAL_MOVE_DOT = Color(0x66000000)

/** The board and controls for one chess game. */
@Suppress("LongMethod", "ViewModelForwarding", "BlankLineBetweenWhenConditions")
@Composable
fun ChessGameScreen(viewModel: ChessGameViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val game by viewModel.game.collectAsStateWithLifecycle()
    var selectedSquare by remember(game?.ply, game?.gameId) { mutableStateOf<Int?>(null) }
    var remainingSeconds by remember { mutableLongStateOf(0L) }

    LaunchedEffect(game?.gameId, game?.ply, game?.phase, game?.turnDeadlineMillis) {
        val deadline = game?.turnDeadlineMillis ?: return@LaunchedEffect
        while (true) {
            val left = ((deadline - nowMillis) / 1000).coerceAtLeast(0)
            remainingSeconds = left
            if (left == 0L) {
                viewModel.checkTurnTimeout(nowMillis)
                break
            }
            delay(1000)
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.chess),
                subtitle = game?.opponentName,
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
    ) { padding ->
        val currentGame = game
        if (currentGame == null) {
            EmptyState(
                icon = MeshtasticIcons.Groups,
                title = stringResource(Res.string.chess_game_not_found),
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            return@Scaffold
        }

        val legalMoves =
            remember(selectedSquare, currentGame.ply, currentGame.phase) {
                selectedSquare?.let { currentGame.position.legalMovesFrom(it) }.orEmpty()
            }

        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = gameStatus(currentGame),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (currentGame.phase == ChessGamePhase.PLAYING && currentGame.turnDeadlineMillis != null) {
                Text(
                    text = "${remainingSeconds}s",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ChessBoard(
                game = currentGame,
                selectedSquare = selectedSquare,
                legalMoves = legalMoves,
                onSquare = { square ->
                    if (!currentGame.isLocalTurn) return@ChessBoard
                    val piece = currentGame.position.pieceAt(square)
                    selectedSquare =
                        when {
                            selectedSquare == null -> square.takeIf { piece?.side == currentGame.localSide }

                            square == selectedSquare -> null

                            else -> {
                                val destination = legalMoves.firstOrNull { it.to == square }
                                if (destination != null) {
                                    viewModel.playMove(destination)
                                    null
                                } else {
                                    square.takeIf { piece?.side == currentGame.localSide }
                                }
                            }
                        }
                },
            )

            GameControls(game = currentGame, viewModel = viewModel)

            Text(
                text =
                "${currentGame.gameId} · ${currentGame.dialect.name.lowercase()} · " +
                    currentGame.transport.name.lowercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun GameControls(game: ChessGameSession, viewModel: ChessGameViewModel) {
    if (game.phase != ChessGamePhase.PLAYING) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (game.drawOfferedBy == game.localSide.opposite) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.respondToDraw(true) }) {
                    Text(stringResource(Res.string.chess_accept_draw))
                }
                TextButton(onClick = { viewModel.respondToDraw(false) }) {
                    Text(stringResource(Res.string.chess_decline_draw))
                }
            }
        }
        if (game.position.canClaimThreefoldRepetition()) {
            OutlinedButton(onClick = { viewModel.claimDraw(ClaimableDraw.THREEFOLD_REPETITION) }) {
                Text(stringResource(Res.string.chess_claim_threefold))
            }
        }
        if (game.position.canClaimFiftyMoveDraw()) {
            OutlinedButton(onClick = { viewModel.claimDraw(ClaimableDraw.FIFTY_MOVE_RULE) }) {
                Text(stringResource(Res.string.chess_claim_fifty))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { viewModel.offerDraw() }) {
                Text(stringResource(Res.string.chess_offer_draw))
            }
            TextButton(onClick = { viewModel.resign() }) {
                Text(stringResource(Res.string.chess_resign))
            }
        }
    }
}

@Composable
private fun ChessBoard(
    game: ChessGameSession,
    selectedSquare: Int?,
    legalMoves: List<ChessMove>,
    onSquare: (Int) -> Unit,
) {
    val localWhite = game.localSide == ChessSide.WHITE
    Column(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
        for (row in 0..7) {
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                for (column in 0..7) {
                    val rank = if (localWhite) 7 - row else row
                    val file = if (localWhite) column else 7 - column
                    val square = rank * 8 + file
                    val piece = game.position.pieceAt(square)
                    val isSelected = selectedSquare == square
                    val isLegal = legalMoves.any { it.to == square }
                    val background =
                        when {
                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                            isLegal -> MaterialTheme.colorScheme.secondaryContainer
                            (rank + file) % 2 == 0 -> LIGHT_SQUARE
                            else -> DARK_SQUARE
                        }
                    Box(
                        modifier =
                        Modifier.weight(1f).fillMaxHeight().background(background).clickable { onSquare(square) },
                        contentAlignment = Alignment.Center,
                    ) {
                        piece?.let {
                            Text(
                                text = it.symbol,
                                fontSize = 30.sp,
                                color = if (it.side == ChessSide.WHITE) Color.White else Color.Black,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (isLegal) {
                            Box(modifier = Modifier.size(12.dp).background(LEGAL_MOVE_DOT, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Suppress("BlankLineBetweenWhenConditions")
@Composable
private fun gameStatus(game: ChessGameSession): String {
    val result = game.result
    if (result != null) {
        val outcome =
            when (result.reason) {
                ChessFinishReason.CHECKMATE -> stringResource(Res.string.chess_checkmate)
                ChessFinishReason.STALEMATE -> stringResource(Res.string.chess_stalemate)
                ChessFinishReason.DRAW_AGREED -> stringResource(Res.string.chess_draw_agreed)
                ChessFinishReason.DRAW_CLAIMED -> stringResource(Res.string.chess_draw_claimed)
                ChessFinishReason.INSUFFICIENT_MATERIAL -> stringResource(Res.string.chess_insufficient_material)
                ChessFinishReason.RESIGNATION -> stringResource(Res.string.chess_resigned)
                ChessFinishReason.TIMEOUT -> stringResource(Res.string.chess_timeout)
            }
        val winner =
            when {
                result.winner == null -> stringResource(Res.string.chess_draw)
                result.winner == game.localSide -> stringResource(Res.string.chess_you_win)
                else -> stringResource(Res.string.chess_you_lose)
            }
        return formatString(stringResource(Res.string.chess_result), winner, outcome)
    }
    return when (game.phase) {
        ChessGamePhase.INVITING -> stringResource(Res.string.chess_waiting)

        ChessGamePhase.DECLINED -> stringResource(Res.string.chess_declined)

        ChessGamePhase.PLAYING -> {
            val turn =
                if (game.isLocalTurn) {
                    stringResource(Res.string.chess_your_turn)
                } else {
                    stringResource(Res.string.chess_opponent_turn)
                }
            val side =
                if (game.localSide == ChessSide.WHITE) {
                    stringResource(Res.string.chess_white)
                } else {
                    stringResource(Res.string.chess_black)
                }
            val check =
                if (game.position.outcome == ChessOutcome.CHECK) {
                    " ${stringResource(Res.string.chess_check)}"
                } else {
                    ""
                }
            "$turn ($side)$check"
        }

        ChessGamePhase.FINISHED -> stringResource(Res.string.chess_game_not_found)
    }
}

private val ChessPiece.symbol: String
    get() =
        when (type) {
            ChessPieceType.KING -> if (side == ChessSide.WHITE) "♔" else "♚"
            ChessPieceType.QUEEN -> if (side == ChessSide.WHITE) "♕" else "♛"
            ChessPieceType.ROOK -> if (side == ChessSide.WHITE) "♖" else "♜"
            ChessPieceType.BISHOP -> if (side == ChessSide.WHITE) "♗" else "♝"
            ChessPieceType.KNIGHT -> if (side == ChessSide.WHITE) "♘" else "♞"
            ChessPieceType.PAWN -> if (side == ChessSide.WHITE) "♙" else "♟"
        }
