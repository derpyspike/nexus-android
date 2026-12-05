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
package org.meshtastic.app.map.adsb

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.meshtastic.app.map.androidCustomRasterBasemaps
import org.meshtastic.core.ui.util.AircraftMapItem
import org.meshtastic.feature.map.maplibre.MapLibreAircraftMap

/** Flavor-unified entry point for the ADS-B aircraft map. MapLibre implementation. */
@Composable
fun AircraftMap(aircraft: List<AircraftMapItem>, modifier: Modifier = Modifier) = MapLibreAircraftMap(
    aircraft = aircraft,
    modifier = modifier,
    customBasemaps = { androidCustomRasterBasemaps() },
)
