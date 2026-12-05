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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.chess_games_channel_missing
import org.meshtastic.core.resources.chess_protocol
import org.meshtastic.core.resources.chess_start
import org.meshtastic.core.resources.chess_starting
import org.meshtastic.core.resources.chess_transport
import org.meshtastic.core.resources.chess_transport_direct
import org.meshtastic.core.resources.chess_transport_games
import org.meshtastic.core.resources.chess_transport_games_summary
import org.meshtastic.core.resources.mines_game_title
import org.meshtastic.core.resources.mines_new_game
import org.meshtastic.core.resources.mines_protocol_jentastic
import org.meshtastic.core.resources.mines_protocol_jentastic_summary
import org.meshtastic.core.resources.mines_protocol_legacy
import org.meshtastic.core.resources.mines_protocol_legacy_summary
import org.meshtastic.core.ui.component.MainAppBar

/** Lets the user choose the dialect and transport before inviting a node to a mines duel. */
@Suppress("LongMethod")
@Composable
fun MinesGameSelectionScreen(
    nodeId: String,
    viewModel: MinesGameViewModel,
    onNavigateUp: () -> Unit,
    onStartGame: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val node = remember(nodeId) { viewModel.getNode(nodeId) }
    val opponentName = remember(node) { node.user.long_name.ifBlank { node.user.short_name.ifBlank { node.user.id } } }
    val channelAvailable by viewModel.gamesChannelAvailable.collectAsStateWithLifecycle()
    var dialect by remember { mutableStateOf(MinesDialect.JENTASTIC_V1) }
    var transport by remember { mutableStateOf(MinesTransport.DIRECT) }
    var starting by remember { mutableStateOf(false) }

    SideEffect {
        if (!channelAvailable && transport == MinesTransport.GAMES_CHANNEL) transport = MinesTransport.DIRECT
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.mines_new_game),
                subtitle = opponentName,
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(stringResource(Res.string.mines_game_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.chess_protocol), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = dialect == MinesDialect.JENTASTIC_V1,
                    onClick = { dialect = MinesDialect.JENTASTIC_V1 },
                    label = { Text(stringResource(Res.string.mines_protocol_jentastic)) },
                )
                FilterChip(
                    selected = dialect == MinesDialect.LEGACY_V1,
                    onClick = { dialect = MinesDialect.LEGACY_V1 },
                    label = { Text(stringResource(Res.string.mines_protocol_legacy)) },
                )
            }
            Text(
                text =
                stringResource(
                    if (dialect == MinesDialect.JENTASTIC_V1) {
                        Res.string.mines_protocol_jentastic_summary
                    } else {
                        Res.string.mines_protocol_legacy_summary
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(stringResource(Res.string.chess_transport), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = transport == MinesTransport.DIRECT,
                    onClick = { transport = MinesTransport.DIRECT },
                    label = { Text(stringResource(Res.string.chess_transport_direct)) },
                )
                FilterChip(
                    selected = transport == MinesTransport.GAMES_CHANNEL,
                    onClick = { transport = MinesTransport.GAMES_CHANNEL },
                    enabled = channelAvailable && dialect == MinesDialect.JENTASTIC_V1,
                    label = { Text(stringResource(Res.string.chess_transport_games)) },
                )
            }
            if (!channelAvailable) {
                Text(
                    text = stringResource(Res.string.chess_games_channel_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (transport == MinesTransport.GAMES_CHANNEL) {
                Text(
                    text = stringResource(Res.string.chess_transport_games_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        starting = true
                        viewModel.invite(node, opponentName, dialect, transport, onStartGame)
                    },
                    enabled = !starting && node.user.id.startsWith("!"),
                ) {
                    Text(stringResource(if (starting) Res.string.chess_starting else Res.string.chess_start))
                }
            }
            Text(
                text = node.user.id,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
