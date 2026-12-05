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
package org.meshtastic.feature.messaging.games

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.meshtastic.core.common.state.HiddenFeaturesUnlock
import org.meshtastic.feature.messaging.games.chess.ChessInvitationHost
import org.meshtastic.feature.messaging.games.fleet.FleetInvitationHost
import org.meshtastic.feature.messaging.games.mines.MinesInvitationHost

/**
 * Whether the message-based games are reachable. They are being reworked, so they stay hidden until the app-version
 * easter egg ([HiddenFeaturesUnlock], five quick taps on the version row in Settings) is triggered. The unlock is
 * process-scoped, so the games are hidden again on the next launch.
 */
@Composable
fun rememberGamesUnlocked(): Boolean {
    val unlock = koinInject<HiddenFeaturesUnlock>()
    val unlocked by unlock.unlocked.collectAsStateWithLifecycle()
    return unlocked
}

/**
 * App-wide hosts for incoming game invitations. Nothing is composed while the games are locked, so the coordinators do
 * not observe conversations, no invitation dialog can appear and no game packet is ever sent on the user's behalf.
 */
@Composable
fun GameInvitationHosts(onOpenChess: (String) -> Unit, onOpenMines: (String) -> Unit, onOpenFleet: (String) -> Unit) {
    if (!rememberGamesUnlocked()) return
    ChessInvitationHost(onOpenChess)
    MinesInvitationHost(onOpenMines)
    FleetInvitationHost(onOpenFleet)
}
