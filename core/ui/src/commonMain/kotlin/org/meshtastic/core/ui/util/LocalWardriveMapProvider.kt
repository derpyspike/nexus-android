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
import org.meshtastic.core.ui.component.PlaceholderScreen

/** One reception to draw: where the phone was, in the colour the caller chose for its signal. */
data class WardriveMapPoint(val latitude: Double, val longitude: Double, val colorArgb: Int)

/** An estimated transmitter position with the radius of its uncertainty. [rough] estimates are drawn muted. */
data class WardriveMapEstimate(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val label: String,
    val rough: Boolean,
)

/**
 * Provides the wardrive coverage map: a dot per reception and a labelled circle per estimated transmitter. Platform map
 * engines install their own implementation; without one a placeholder is shown.
 */
@Suppress("Wrapping", "CompositionLocalAllowlist")
val LocalWardriveMapProvider =
    compositionLocalOf<
        @Composable (
            points: List<WardriveMapPoint>,
            estimates: List<WardriveMapEstimate>,
            modifier: Modifier,
        ) -> Unit,
        > {
        { _, _, _ -> PlaceholderScreen("Wardrive Map") }
    }
