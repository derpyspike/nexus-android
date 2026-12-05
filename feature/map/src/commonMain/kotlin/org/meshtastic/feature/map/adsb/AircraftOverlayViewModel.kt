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
package org.meshtastic.feature.map.adsb

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.repository.AdsbRepository
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.adsb_show_on_map
import org.meshtastic.core.resources.adsb_show_on_map_summary
import org.meshtastic.core.ui.component.SwitchPreference
import org.meshtastic.core.ui.util.AircraftMapItem
import org.meshtastic.core.ui.util.toAircraftMapItems
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed

/** The aircraft the mesh map draws: those from the ADS-B screen with a position, none while the toggle is off. */
@KoinViewModel
class AircraftOverlayViewModel(adsbRepository: AdsbRepository, private val uiPrefs: UiPrefs) : ViewModel() {
    val show: StateFlow<Boolean> = uiPrefs.showAircraftOnMap

    val aircraft: StateFlow<List<AircraftMapItem>> =
        combine(
            adsbRepository.aircraft,
            uiPrefs.showAircraftOnMap,
            flow {
                while (true) {
                    emit(nowMillis)
                    delay(CLOCK_TICK_MILLIS)
                }
            },
        ) { aircraft, show, now ->
            if (show) aircraft.toAircraftMapItems(now) else emptyList()
        }
            .stateInWhileSubscribed(initialValue = emptyList())

    fun setShow(show: Boolean) = uiPrefs.setShowAircraftOnMap(show)

    private companion object {
        /** Often enough for aircraft to turn grey on time, rarely enough not to redraw the map for nothing. */
        const val CLOCK_TICK_MILLIS = 10_000L
    }
}

/** The switch for aircraft on the mesh map, for a map's layers sheet. */
@Composable
fun AircraftMapToggle(modifier: Modifier = Modifier, viewModel: AircraftOverlayViewModel = koinViewModel()) {
    val show by viewModel.show.collectAsStateWithLifecycle()
    SwitchPreference(
        modifier = modifier,
        title = stringResource(Res.string.adsb_show_on_map),
        summary = stringResource(Res.string.adsb_show_on_map_summary),
        checked = show,
        enabled = true,
        onCheckedChange = viewModel::setShow,
    )
}
