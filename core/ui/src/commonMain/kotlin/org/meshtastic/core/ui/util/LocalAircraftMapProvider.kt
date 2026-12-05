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
package org.meshtastic.core.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import org.meshtastic.core.model.AdsbFix
import org.meshtastic.core.model.Aircraft
import org.meshtastic.core.ui.component.PlaceholderScreen
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A point of an aircraft's track or heading line. */
data class AircraftMapPoint(val latitude: Double, val longitude: Double)

/**
 * One aircraft to draw: a chip with [label] at its position, its [track] so far, and a line to where it will be in a
 * minute at its current speed ([ahead], null without speed and heading). [stale] aircraft have not been heard for a
 * while and are drawn grey; [guessed] positions came from one frame placed near the receiving node.
 */
data class AircraftMapItem(
    val id: String,
    val label: String,
    val latitude: Double,
    val longitude: Double,
    val track: List<AircraftMapPoint>,
    val ahead: AircraftMapPoint?,
    val stale: Boolean,
    val guessed: Boolean,
)

/** Aircraft without a frame for this long are drawn grey. */
const val AIRCRAFT_STALE_MILLIS = 60_000L

private const val METERS_PER_NM = 1852.0
private const val MINUTES_PER_HOUR = 60.0
private const val METERS_PER_DEGREE = 111_320.0
private const val DEGREES = 180.0
private const val FEET_PER_FLIGHT_LEVEL = 100
private const val FLIGHT_LEVEL_DIGITS = 3

/** The aircraft that have a position, as map items at [now]. */
fun List<Aircraft>.toAircraftMapItems(now: Long): List<AircraftMapItem> = mapNotNull { it.toMapItem(now) }

private fun Aircraft.toMapItem(now: Long): AircraftMapItem? {
    val here = position ?: return null
    val flightLevel = altitudeFeet?.let {
        " FL" + (it / FEET_PER_FLIGHT_LEVEL).toString().padStart(FLIGHT_LEVEL_DIGITS, '0')
    }
    return AircraftMapItem(
        id = icaoHex,
        label = label + flightLevel.orEmpty(),
        latitude = here.latitude,
        longitude = here.longitude,
        track = track.map { AircraftMapPoint(it.latitude, it.longitude) },
        ahead = aheadOf(here.latitude, here.longitude),
        stale = now - lastSeen > AIRCRAFT_STALE_MILLIS,
        guessed = fix == AdsbFix.RECEIVER,
    )
}

/** Where the aircraft will be in a minute at its speed and heading, on a flat-earth approximation. */
private fun Aircraft.aheadOf(latitude: Double, longitude: Double): AircraftMapPoint? {
    val speed = speedKnots
    val heading = headingDegrees
    if (speed == null || heading == null) return null
    val meters = speed * METERS_PER_NM / MINUTES_PER_HOUR
    val radians = heading * PI / DEGREES
    val north = meters * cos(radians) / METERS_PER_DEGREE
    val east = meters * sin(radians) / (METERS_PER_DEGREE * cos(latitude * PI / DEGREES))
    return AircraftMapPoint(latitude + north, longitude + east)
}

/**
 * Provides the ADS-B aircraft map: a chip per aircraft with its track and heading line. Platform map engines install
 * their own implementation; without one a placeholder is shown.
 */
@Suppress("Wrapping", "CompositionLocalAllowlist")
val LocalAircraftMapProvider =
    compositionLocalOf<@Composable (aircraft: List<AircraftMapItem>, modifier: Modifier) -> Unit> {
        { _, _ -> PlaceholderScreen("Aircraft Map") }
    }
