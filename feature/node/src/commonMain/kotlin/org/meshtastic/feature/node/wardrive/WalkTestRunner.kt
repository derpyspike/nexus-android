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
package org.meshtastic.feature.node.wardrive

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.Single
import org.meshtastic.core.common.di.ServiceScope
import org.meshtastic.core.repository.QuietTraceroutes
import org.meshtastic.core.repository.WardriveRepository
import org.meshtastic.feature.node.detail.NodeRequestActions

/** The node a walk test is tracing, how often, and how many requests went out; [target] null means none runs. */
data class WalkTestState(
    val target: Int? = null,
    val intervalSeconds: Int = WALK_TEST_DEFAULT_SECONDS,
    val sent: Int = 0,
)

/** The firmware answers one traceroute per 30 seconds, so nothing faster is offered. */
const val WALK_TEST_MIN_SECONDS = 30
const val WALK_TEST_MAX_SECONDS = 3600
const val WALK_TEST_DEFAULT_SECONDS = 60

/** The interval the user typed, or null when it is not a whole number of seconds inside the allowed range. */
fun walkTestInterval(input: String): Int? =
    input.trim().toIntOrNull()?.takeIf { it in WALK_TEST_MIN_SECONDS..WALK_TEST_MAX_SECONDS }

private const val MS_PER_SECOND = 1000L

/**
 * A walk test: while a wardrive session records, traces one chosen node at a fixed interval. Each reply is stored by
 * the session like any other packet, with the phone's position; a reply that came straight back also carries how that
 * node heard us, so one walk measures the link in both directions.
 *
 * It runs only because the user started it, only while a session records, and stops with the session. It goes through
 * the same request path as the traceroute button, so the 30-second limit and the cooldown shown there stay true.
 */
@Single
class WalkTestRunner(
    private val wardriveRepository: WardriveRepository,
    private val nodeRequestActions: NodeRequestActions,
    private val quietTraceroutes: QuietTraceroutes,
    private val scope: ServiceScope,
) {
    private val _state = MutableStateFlow(WalkTestState())
    val state: StateFlow<WalkTestState> = _state.asStateFlow()
    private var job: Job? = null

    fun start(target: Int, name: String, intervalSeconds: Int) {
        stop()
        val interval = intervalSeconds.coerceIn(WALK_TEST_MIN_SECONDS, WALK_TEST_MAX_SECONDS)
        _state.value = WalkTestState(target = target, intervalSeconds = interval)
        quietTraceroutes.target.value = target
        job = scope.launch {
            try {
                while (wardriveRepository.activeSessionId.value != null) {
                    nodeRequestActions.requestTraceroute(target, name)
                    _state.update { it.copy(sent = it.sent + 1) }
                    delay(interval * MS_PER_SECOND)
                }
            } finally {
                // Ended by the session stopping, or cancelled: either way nothing is being traced any more.
                if (_state.value.target == target) clear()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        clear()
    }

    private fun clear() {
        _state.update { it.copy(target = null) }
        quietTraceroutes.target.value = null
    }
}
