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

package org.meshtastic.app.map.wardrive

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import org.meshtastic.core.ui.util.WardriveMapEstimate
import org.meshtastic.core.ui.util.WardriveMapPoint

private const val DEFAULT_ZOOM = 13f
private const val BOUNDS_PADDING_PX = 100

/** Each dot is its own map object here, so a long session is thinned to this many evenly spaced receptions. */
private const val MAX_POINTS = 1_500
private const val POINT_RADIUS_METERS = 12.0
private val GoodColor = Color(0xFFFF8C00)

/** Flavor-unified entry point for the wardrive coverage map. Google Maps implementation. */
@Composable
fun WardriveMap(points: List<WardriveMapPoint>, estimates: List<WardriveMapEstimate>, modifier: Modifier = Modifier) {
    val shown =
        remember(points) {
            val stride = points.size / MAX_POINTS + 1
            if (stride == 1) points else points.filterIndexed { index, _ -> index % stride == 0 }
        }
    val cameraState = rememberCameraPositionState {
        val first = points.firstOrNull()?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(0.0, 0.0)
        position = CameraPosition.fromLatLngZoom(first, DEFAULT_ZOOM)
    }
    LaunchedEffect(estimates, shown.size / 200) {
        val all = shown.map { LatLng(it.latitude, it.longitude) } + estimates.map { LatLng(it.latitude, it.longitude) }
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
        estimates.forEach { estimate ->
            val center = LatLng(estimate.latitude, estimate.longitude)
            val color = if (estimate.rough) Color.Gray else GoodColor
            Circle(
                center = center,
                radius = estimate.radiusMeters,
                fillColor = color.copy(alpha = if (estimate.rough) 0.08f else 0.18f),
                strokeColor = color,
                strokeWidth = 2f,
            )
            Marker(state = rememberUpdatedMarkerState(position = center), title = estimate.label)
        }
        shown.forEach { point ->
            Circle(
                center = LatLng(point.latitude, point.longitude),
                radius = POINT_RADIUS_METERS,
                fillColor = Color(point.colorArgb),
                strokeColor = Color.White,
                strokeWidth = 1f,
            )
        }
    }
}
