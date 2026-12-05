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
package org.meshtastic.feature.map.maplibre

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.convertToColor
import org.maplibre.compose.expressions.dsl.feature
import org.maplibre.compose.expressions.value.LineCap
import org.maplibre.compose.expressions.value.LineJoin
import org.maplibre.compose.layers.LineLayer
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.LineString
import org.maplibre.spatialk.geojson.Point
import org.meshtastic.core.ui.util.AircraftMapItem
import org.meshtastic.core.ui.util.AircraftMapPoint
import org.meshtastic.feature.map.maplibre.component.customRasterBasemaps
import org.meshtastic.feature.map.maplibre.component.rememberBasemapSelection
import org.meshtastic.feature.map.maplibre.geojson.MapChipKey
import org.meshtastic.feature.map.maplibre.geojson.NodeFeatureKeys
import org.meshtastic.feature.map.maplibre.geojson.featureValue
import org.meshtastic.feature.map.maplibre.geojson.rememberFeatureSource
import org.meshtastic.feature.map.maplibre.geojson.toCssHex
import org.meshtastic.feature.map.maplibre.layers.MapChipLayer
import org.meshtastic.feature.map.maplibre.style.Basemap
import org.maplibre.spatialk.geojson.Position as GeoPosition

/** Sky blue for aircraft heard in the last minute, grey for older ones. */
private val AircraftColor = Color(0xFF0288D1)
private val StaleAircraftColor = Color(0xFF9E9E9E)
private const val COLOR_KEY = "color"
private const val TRACK_OPACITY = 0.7f
private const val INITIAL_ZOOM = 8.0
private const val REFRAME_EVERY = 5

/**
 * The ADS-B aircraft map: a chip per aircraft with call sign and flight level, its track so far and a line to where it
 * will be in a minute. Grey aircraft have not been heard for a minute; outlined chips are one-frame guesses placed near
 * the receiving node.
 */
@Composable
fun MapLibreAircraftMap(
    aircraft: List<AircraftMapItem>,
    modifier: Modifier = Modifier,
    customBasemaps: @Composable () -> List<Basemap.Raster> = { customRasterBasemaps() },
) {
    // Null for the one frame before the basemap preference has loaded from disk; see rememberBasemapSelection.
    val basemaps = rememberBasemapSelection(customBasemaps()) ?: return
    val start =
        aircraft.firstOrNull()?.let { GeoPosition(longitude = it.longitude, latitude = it.latitude) }
            ?: GeoPosition(longitude = 0.0, latitude = 0.0)
    val mapState =
        rememberSecondaryMapState(basemaps, CameraPosition(center = start, zoom = INITIAL_ZOOM)) {
            AircraftLayers(aircraft)
        }

    // Re-frame when a few aircraft came or went, not on every position report.
    FitBoundsOnceVisible(mapState = mapState, key = aircraft.size / REFRAME_EVERY) {
        aircraft
            .map { GeoPosition(longitude = it.longitude, latitude = it.latitude) }
            .takeIf { it.isNotEmpty() }
            ?.let(::positionsBoundingBox)
    }

    Box(modifier = modifier) {
        SecondaryMapSurface(mapState = mapState, basemaps = basemaps)
        SecondaryMapChrome(mapState = mapState, basemaps = basemaps)
    }
}

/** Tracks, heading lines and chips for [aircraft]; also drawn over the mesh map when aircraft are shown there. */
@Composable
internal fun AircraftLayers(aircraft: List<AircraftMapItem>) {
    val lines =
        rememberFeatureSource(aircraft) {
            FeatureCollection(
                aircraft.flatMap { item ->
                    val color = item.color().toArgb().toCssHex()
                    listOfNotNull(
                        item.track.takeIf { it.size >= 2 }?.let { line(it, color) },
                        item.ahead?.let { line(listOf(AircraftMapPoint(item.latitude, item.longitude), it), color) },
                    )
                },
            )
        }
    LineLayer(
        id = "aircraft-lines",
        source = lines,
        cap = const(LineCap.Round),
        join = const(LineJoin.Round),
        color = feature[COLOR_KEY].convertToColor(const(AircraftColor)),
        width = const(2.dp),
        opacity = const(TRACK_OPACITY),
    )

    val chips = remember(aircraft) { aircraft.map { it.toMapChip() } }
    val points =
        rememberFeatureSource(aircraft) {
            FeatureCollection(
                aircraft.mapIndexed { index, item ->
                    Feature<Point, JsonObject?>(
                        geometry = Point(GeoPosition(longitude = item.longitude, latitude = item.latitude)),
                        properties = buildJsonObject { put(NodeFeatureKeys.CHIP, chips[index].featureValue()) },
                    )
                },
            )
        }
    MapChipLayer(id = "aircraft-chips", source = points, chips = chips)
}

private fun line(points: List<AircraftMapPoint>, color: String) = Feature<LineString, JsonObject?>(
    geometry = LineString(points.map { GeoPosition(longitude = it.longitude, latitude = it.latitude) }),
    properties = buildJsonObject { put(COLOR_KEY, color) },
)

private fun AircraftMapItem.color() = if (stale) StaleAircraftColor else AircraftColor

private fun AircraftMapItem.toMapChip() = MapChipKey(
    label = label,
    background = color().toArgb(),
    foreground = Color.White.toArgb(),
    outlined = guessed,
)
