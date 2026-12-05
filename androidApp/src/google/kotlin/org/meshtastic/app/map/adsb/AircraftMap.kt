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

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import org.meshtastic.core.ui.util.AircraftMapItem
import org.meshtastic.core.ui.util.AircraftMapPoint

private const val DEFAULT_ZOOM = 8f
private const val BOUNDS_PADDING_PX = 100
private const val REFRAME_EVERY = 5
private const val LINE_WIDTH = 5f
private const val STALE_ALPHA = 0.5f
private const val GUESSED_ALPHA = 0.75f
private val AircraftColor = Color(0xFF0288D1)
private val StaleAircraftColor = Color(0xFF9E9E9E)

/** Flavor-unified entry point for the ADS-B aircraft map. Google Maps implementation. */
@Composable
fun AircraftMap(aircraft: List<AircraftMapItem>, modifier: Modifier = Modifier) {
    val cameraState = rememberCameraPositionState {
        val first = aircraft.firstOrNull()?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(0.0, 0.0)
        position = CameraPosition.fromLatLngZoom(first, DEFAULT_ZOOM)
    }
    LaunchedEffect(aircraft.size / REFRAME_EVERY) {
        val all = aircraft.map { LatLng(it.latitude, it.longitude) }
        if (all.size >= 2) {
            val bounds = LatLngBounds.builder().also { builder -> all.forEach(builder::include) }.build()
            cameraState.animate(CameraUpdateFactory.newLatLngBounds(bounds, BOUNDS_PADDING_PX))
        } else if (all.size == 1) {
            cameraState.animate(CameraUpdateFactory.newLatLngZoom(all.first(), DEFAULT_ZOOM))
        }
    }
    GoogleMap(
        mapColorScheme = if (isSystemInDarkTheme()) ComposeMapColorScheme.DARK else ComposeMapColorScheme.LIGHT,
        modifier = modifier,
        uiSettings = MapUiSettings(zoomControlsEnabled = true, mapToolbarEnabled = false, compassEnabled = true),
        cameraPositionState = cameraState,
    ) {
        AircraftOverlay(aircraft)
    }
}

/**
 * A blue marker per aircraft titled with its call sign and flight level, its track and a line to where it will be in a
 * minute. Grey and faded once quiet for a minute; one-frame guesses near the node are a little faded too.
 */
@Composable
@GoogleMapComposable
fun AircraftOverlay(aircraft: List<AircraftMapItem>) {
    aircraft.forEach { item ->
        key(item.id) {
            val color = if (item.stale) StaleAircraftColor else AircraftColor
            if (item.track.size >= 2) {
                Polyline(points = item.track.map { it.toLatLng() }, color = color, width = LINE_WIDTH)
            }
            item.ahead?.let { ahead ->
                Polyline(
                    points = listOf(LatLng(item.latitude, item.longitude), ahead.toLatLng()),
                    color = color,
                    width = LINE_WIDTH,
                )
            }
            Marker(
                state = rememberUpdatedMarkerState(position = LatLng(item.latitude, item.longitude)),
                title = item.label,
                alpha =
                if (item.stale) {
                    STALE_ALPHA
                } else if (item.guessed) {
                    GUESSED_ALPHA
                } else {
                    1f
                },
                icon =
                BitmapDescriptorFactory.defaultMarker(
                    if (item.stale) BitmapDescriptorFactory.HUE_VIOLET else BitmapDescriptorFactory.HUE_AZURE,
                ),
            )
        }
    }
}

private fun AircraftMapPoint.toLatLng() = LatLng(latitude, longitude)
