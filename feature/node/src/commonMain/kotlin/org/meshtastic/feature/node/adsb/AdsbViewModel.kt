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
package org.meshtastic.feature.node.adsb

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.AdsbStats
import org.meshtastic.core.model.Aircraft
import org.meshtastic.core.repository.AdsbRepository
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.UiText
import org.meshtastic.core.resources.nexus_channel_missing
import org.meshtastic.core.resources.nexus_command_refused
import org.meshtastic.core.resources.nexus_command_sent
import org.meshtastic.core.ui.util.SnackbarManager
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.domain.usecase.NexusCommandSendResult
import org.meshtastic.feature.node.domain.usecase.ObserveNexusExchangesUseCase
import org.meshtastic.feature.node.domain.usecase.SendNexusCommandUseCase
import org.meshtastic.feature.node.model.AdsbReply
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.RAW_MODE_ON_COMMAND
import org.meshtastic.feature.node.model.dispatchPrefix
import org.meshtastic.feature.node.model.latestAdsbReply

/** What the ADS-B screen shows: the aircraft as of [now], so ages and grey markers move on without new frames. */
data class AdsbUiState(
    val aircraft: List<Aircraft> = emptyList(),
    val stats: AdsbStats = AdsbStats(),
    val now: Long = 0,
    val reply: AdsbReply? = null,
)

/** The ADS-B screen: aircraft from the live list, and `SETADSB` for the connected node. */
@KoinViewModel
class AdsbViewModel(
    private val adsbRepository: AdsbRepository,
    private val sendNexusCommandUseCase: SendNexusCommandUseCase,
    private val snackbarManager: SnackbarManager,
    private val uiPrefs: UiPrefs,
    observeNexusExchanges: ObserveNexusExchangesUseCase,
) : ViewModel() {
    private val clock: Flow<Long> = flow {
        while (true) {
            emit(nowMillis)
            delay(CLOCK_TICK_MILLIS)
        }
    }

    val state: StateFlow<AdsbUiState> =
        combine(
            adsbRepository.aircraft,
            adsbRepository.stats,
            clock,
            observeNexusExchanges().map(::latestAdsbReply),
        ) { aircraft, stats, now, reply ->
            AdsbUiState(aircraft = aircraft, stats = stats, now = now, reply = reply)
        }
            .stateInWhileSubscribed(initialValue = AdsbUiState())

    val showOnMap: StateFlow<Boolean> = uiPrefs.showAircraftOnMap

    fun setShowOnMap(show: Boolean) = uiPrefs.setShowAircraftOnMap(show)

    /** Sends `command` (without prefix) to the connected node. */
    fun send(command: String) {
        viewModelScope.launch { sendAndReport("${NexusTarget.Local.dispatchPrefix()} $command") }
    }

    fun turnRawOn() {
        viewModelScope.launch { sendAndReport(RAW_MODE_ON_COMMAND) }
    }

    fun clear() {
        viewModelScope.launch { adsbRepository.clear() }
    }

    private suspend fun sendAndReport(command: String) {
        val text =
            when (sendNexusCommandUseCase(command)) {
                NexusCommandSendResult.SENT -> Res.string.nexus_command_sent
                NexusCommandSendResult.REFUSED -> Res.string.nexus_command_refused
                NexusCommandSendResult.CHANNEL_MISSING -> Res.string.nexus_channel_missing
            }
        snackbarManager.showSnackbar(UiText.Resource(text).resolve())
    }

    private companion object {
        const val CLOCK_TICK_MILLIS = 5_000L
    }
}
