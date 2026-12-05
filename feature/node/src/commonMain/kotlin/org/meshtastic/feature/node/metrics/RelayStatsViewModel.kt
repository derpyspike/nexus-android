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
package org.meshtastic.feature.node.metrics

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.domain.usecase.ObserveRelayTrafficUseCase
import org.meshtastic.feature.node.domain.usecase.RelayStats
import org.meshtastic.feature.node.model.RelayCollision
import org.meshtastic.feature.node.model.TimeFrame
import org.meshtastic.feature.node.model.relayCollisions

@KoinViewModel
class RelayStatsViewModel(observeRelayTraffic: ObserveRelayTrafficUseCase, nodeRepository: NodeRepository) :
    ViewModel() {
    private val _timeFrame = MutableStateFlow(TimeFrame.TWENTY_FOUR_HOURS)
    val timeFrame: StateFlow<TimeFrame> = _timeFrame.asStateFlow()

    /** The window start is fixed when the time frame is picked; packets keep arriving into it live. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val stats: StateFlow<RelayStats> =
        _timeFrame
            .flatMapLatest { frame -> observeRelayTraffic(frame.sinceMillis()) }
            .stateInWhileSubscribed(initialValue = RelayStats())

    /** Relay bytes several known nodes share. They depend on the node list only, not on the time frame. */
    val collisions: StateFlow<List<RelayCollision>> =
        combine(nodeRepository.nodeDBbyNum, nodeRepository.ourNodeInfo) { nodes, ourNode ->
            relayCollisions(nodes.values, ourNode?.num)
        }
            .stateInWhileSubscribed(initialValue = emptyList())

    fun setTimeFrame(timeFrame: TimeFrame) {
        _timeFrame.value = timeFrame
    }

    private fun TimeFrame.sinceMillis(): Long =
        if (this == TimeFrame.ALL_TIME) 0 else nowMillis - seconds * MILLIS_PER_SECOND

    companion object {
        /** Windows offered on the relay tab; the log rarely holds more than a week. */
        val TIME_FRAMES =
            listOf(TimeFrame.ONE_HOUR, TimeFrame.TWENTY_FOUR_HOURS, TimeFrame.SEVEN_DAYS, TimeFrame.ALL_TIME)
        private const val MILLIS_PER_SECOND = 1000L
    }
}
