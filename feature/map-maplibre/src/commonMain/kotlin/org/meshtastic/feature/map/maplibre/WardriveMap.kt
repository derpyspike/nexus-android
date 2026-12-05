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
import org.maplibre.compose.expressions.dsl.asBoolean
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.convertToColor
import org.maplibre.compose.expressions.dsl.feature
import org.maplibre.compose.expressions.dsl.not
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.FillLayer
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.Point
import org.maplibre.spatialk.geojson.Polygon
import org.meshtastic.core.ui.util.WardriveMapEstimate
import org.meshtastic.core.ui.util.WardriveMapPoint
import org.meshtastic.feature.map.maplibre.component.customRasterBasemaps
import org.meshtastic.feature.map.maplibre.component.rememberBasemapSelection
import org.meshtastic.feature.map.maplibre.geojson.MapChipKey
import org.meshtastic.feature.map.maplibre.geojson.NodeFeatureKeys
import org.meshtastic.feature.map.maplibre.geojson.circlePolygon
import org.meshtastic.feature.map.maplibre.geojson.featureValue
import org.meshtastic.feature.map.maplibre.geojson.rememberFeatureSource
import org.meshtastic.feature.map.maplibre.geojson.toCssHex
import org.meshtastic.feature.map.maplibre.layers.MapChipLayer
import org.meshtastic.feature.map.maplibre.style.Basemap
import org.meshtastic.feature.map.maplibre.style.MapColors
import org.maplibre.spatialk.geojson.Position as GeoPosition

private const val COLOR_KEY = "color"
private const val ROUGH_KEY = "rough"
private const val POINT_OPACITY = 0.85f
private const val GOOD_FILL_OPACITY = 0.18f
private const val ROUGH_FILL_OPACITY = 0.08f
private const val INITIAL_ZOOM = 12.0
private const val METERS_PER_DEGREE = 111_320.0

/**
 * The wardrive coverage map: one dot per reception in its signal colour, and for every estimated transmitter a circle
 * the size of its uncertainty with a labelled chip at the centre. Rough estimates are grey so they cannot be mistaken
 * for a located transmitter.
 */
@Composable
fun MapLibreWardriveMap(
    points: List<WardriveMapPoint>,
    estimates: List<WardriveMapEstimate>,
    modifier: Modifier = Modifier,
    customBasemaps: @Composable () -> List<Basemap.Raster> = { customRasterBasemaps() },
) {
    // Null for the one frame before the basemap preference has loaded from disk; see rememberBasemapSelection.
    val basemaps = rememberBasemapSelection(customBasemaps()) ?: return
    val start =
        points.firstOrNull()?.let { GeoPosition(longitude = it.longitude, latitude = it.latitude) }
            ?: estimates.firstOrNull()?.let { GeoPosition(longitude = it.longitude, latitude = it.latitude) }
            ?: GeoPosition(longitude = 0.0, latitude = 0.0)

    val mapState =
        rememberSecondaryMapState(basemaps, CameraPosition(center = start, zoom = INITIAL_ZOOM)) {
            EstimateAreaLayers(estimates)
            ReceptionLayer(points)
            EstimateChipLayer(estimates)
        }

    // Re-frame when the set of things drawn changes size, not on every packet that lands inside the current view.
    FitBoundsOnceVisible(mapState = mapState, key = estimates to (points.size / REFRAME_EVERY)) {
        wardriveBoundingBox(points, estimates)
    }

    Box(modifier = modifier) {
        SecondaryMapSurface(mapState = mapState, basemaps = basemaps)
        SecondaryMapChrome(mapState = mapState, basemaps = basemaps)
    }
}

private const val REFRAME_EVERY = 200

@Composable
private fun ReceptionLayer(points: List<WardriveMapPoint>) {
    val source =
        rememberFeatureSource(points) {
            FeatureCollection(
                points.map { point ->
                    Feature<Point, JsonObject?>(
                        geometry = Point(GeoPosition(longitude = point.longitude, latitude = point.latitude)),
                        properties = buildJsonObject { put(COLOR_KEY, point.colorArgb.toCssHex()) },
                    )
                },
            )
        }
    CircleLayer(
        id = "wardrive-points",
        source = source,
        color = feature[COLOR_KEY].convertToColor(const(Color.Gray)),
        radius = const(5.dp),
        strokeColor = const(Color.White),
        strokeWidth = const(1.dp),
        opacity = const(POINT_OPACITY),
    )
}

@Composable
private fun EstimateAreaLayers(estimates: List<WardriveMapEstimate>) {
    val source =
        rememberFeatureSource(estimates) {
            FeatureCollection(
                estimates.map { estimate ->
                    Feature<Polygon, JsonObject?>(
                        geometry = circlePolygon(estimate.latitude, estimate.longitude, estimate.radiusMeters),
                        properties = buildJsonObject { put(ROUGH_KEY, estimate.rough) },
                    )
                },
            )
        }
    FillLayer(
        id = "wardrive-estimate-good",
        source = source,
        filter = !feature[ROUGH_KEY].asBoolean(),
        color = const(MapColors.Highlight),
        opacity = const(GOOD_FILL_OPACITY),
        outlineColor = const(MapColors.Highlight),
    )
    FillLayer(
        id = "wardrive-estimate-rough",
        source = source,
        filter = feature[ROUGH_KEY].asBoolean(),
        color = const(Color.Gray),
        opacity = const(ROUGH_FILL_OPACITY),
        outlineColor = const(Color.Gray),
    )
}

@Composable
private fun EstimateChipLayer(estimates: List<WardriveMapEstimate>) {
    val chips = remember(estimates) { estimates.map { it.toMapChip() } }
    val source =
        rememberFeatureSource(estimates) {
            FeatureCollection(
                estimates.mapIndexed { index, estimate ->
                    Feature<Point, JsonObject?>(
                        geometry = Point(GeoPosition(longitude = estimate.longitude, latitude = estimate.latitude)),
                        properties = buildJsonObject { put(NodeFeatureKeys.CHIP, chips[index].featureValue()) },
                    )
                },
            )
        }
    MapChipLayer(id = "wardrive-estimates", source = source, chips = chips)
}

private fun WardriveMapEstimate.toMapChip() = MapChipKey(
    label = label,
    background = (if (rough) Color.Gray else MapColors.Highlight).toArgb(),
    foreground = Color.White.toArgb(),
    outlined = true,
)

/** Every reception plus each estimate's whole circle, so an estimate outside the driven area is still in view. */
private fun wardriveBoundingBox(points: List<WardriveMapPoint>, estimates: List<WardriveMapEstimate>): BoundingBox? {
    val positions = buildList {
        points.forEach { add(GeoPosition(longitude = it.longitude, latitude = it.latitude)) }
        estimates.forEach { estimate ->
            val delta = estimate.radiusMeters / METERS_PER_DEGREE
            add(GeoPosition(longitude = estimate.longitude - delta, latitude = estimate.latitude - delta))
            add(GeoPosition(longitude = estimate.longitude + delta, latitude = estimate.latitude + delta))
        }
    }
    return if (positions.isEmpty()) null else positionsBoundingBox(positions)
}
