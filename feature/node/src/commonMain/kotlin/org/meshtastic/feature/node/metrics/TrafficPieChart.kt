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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_percent
import org.meshtastic.core.resources.traffic_other

private const val MAX_PIE_SLICES = 6
private const val FULL_CIRCLE_DEGREES = 360f
private const val START_ANGLE_DEGREES = -90f
private const val MAX_SLICE_GAP_DEGREES = 2f
private const val SLICE_GAP_FRACTION = 0.02f
private const val MIN_SLICE_SWEEP_DEGREES = 0.5f
private const val PIE_PERCENT = 100.0

private val PIE_SIZE = 132.dp
private val LEGEND_SWATCH_SIZE = 10.dp

/** Filled pie chart with a legend. Smallest slices are folded into "Other" so the pie stays readable. */
@Composable
internal fun TrafficPieChart(slices: List<TrafficSlice>, modifier: Modifier = Modifier) {
    val otherLabel = stringResource(Res.string.traffic_other)
    val grouped = remember(slices, otherLabel) { groupForPie(slices, MAX_PIE_SLICES, otherLabel) }
    if (grouped.isEmpty()) return
    val total = grouped.sumOf { it.value }.coerceAtLeast(1)
    val colors = trafficChartColors()

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(modifier = Modifier.size(PIE_SIZE)) {
            var startAngle = START_ANGLE_DEGREES
            grouped.forEachIndexed { index, slice ->
                val sweep = slice.value * FULL_CIRCLE_DEGREES / total
                val gap = if (grouped.size > 1) (sweep * SLICE_GAP_FRACTION).coerceAtMost(MAX_SLICE_GAP_DEGREES) else 0f
                drawArc(
                    color = colors[index % colors.size],
                    startAngle = startAngle + gap / 2f,
                    sweepAngle = (sweep - gap).coerceAtLeast(MIN_SLICE_SWEEP_DEGREES),
                    useCenter = true,
                )
                startAngle += sweep
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            grouped.forEachIndexed { index, slice ->
                val percent = slice.value * PIE_PERCENT / total
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                        Modifier.size(LEGEND_SWATCH_SIZE).clip(CircleShape).background(colors[index % colors.size]),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = slice.label,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(Res.string.channel_traffic_percent, NumberFormatter.format(percent, 1)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Keeps the [maxSlices] largest slices and folds the rest into one [otherLabel] slice. */
internal fun groupForPie(slices: List<TrafficSlice>, maxSlices: Int, otherLabel: String): List<TrafficSlice> {
    val sorted = slices.filter { it.value > 0 }.sortedByDescending { it.value }
    val limit = maxSlices.coerceAtLeast(2)
    if (sorted.size <= limit) return sorted
    val others = sorted.drop(limit - 1).sumOf { it.value }
    return sorted.take(limit - 1) + TrafficSlice(otherLabel, others)
}

@ReadOnlyComposable
@Composable
private fun trafficChartColors(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    return listOf(
        scheme.primary,
        scheme.secondary,
        scheme.tertiary,
        scheme.error,
        scheme.primaryContainer,
        scheme.secondaryContainer,
        scheme.tertiaryContainer,
    )
}
