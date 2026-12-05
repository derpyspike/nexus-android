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
package org.meshtastic.feature.node.wardrive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.wardrive_graph_empty
import org.meshtastic.core.resources.wardrive_graph_frequency_error
import org.meshtastic.core.resources.wardrive_graph_missing
import org.meshtastic.core.resources.wardrive_graph_remote_snr
import org.meshtastic.core.resources.wardrive_graph_rssi
import org.meshtastic.core.resources.wardrive_graph_snr
import org.meshtastic.core.resources.wardrive_graph_stats

private val GRAPH_HEIGHT = 140.dp
private const val POINT_RADIUS = 3f
private const val DASH = 8f

/** RSSI, SNR and frequency error of the filtered receptions over time, one graph each. */
@Composable
internal fun WardriveGraphs(packets: List<WardrivePacket>, modifier: Modifier = Modifier) {
    val series =
        remember(packets) {
            WardriveMetric.entries
                .map { metricSeries(packets, it) }
                // Only traceroute replies carry it, so most sessions have none: no empty graph for those.
                .filter { it.metric != WardriveMetric.REMOTE_SNR || it.points.isNotEmpty() }
        }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        series.forEach { MetricCard(it) }
    }
}

private val WardriveMetric.titleRes: StringResource
    get() =
        when (this) {
            WardriveMetric.RSSI -> Res.string.wardrive_graph_rssi
            WardriveMetric.SNR -> Res.string.wardrive_graph_snr
            WardriveMetric.REMOTE_SNR -> Res.string.wardrive_graph_remote_snr
            WardriveMetric.FREQUENCY_ERROR -> Res.string.wardrive_graph_frequency_error
        }

@Composable
private fun MetricCard(series: MetricSeries, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = stringResource(series.metric.titleRes), style = MaterialTheme.typography.titleSmall)
            val min = series.min
            val max = series.max
            val average = series.average
            if (min == null || max == null || average == null) {
                Text(text = stringResource(Res.string.wardrive_graph_empty), style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    text =
                    stringResource(
                        Res.string.wardrive_graph_stats,
                        NumberFormatter.format(min, 1),
                        NumberFormatter.format(average, 1),
                        NumberFormatter.format(max, 1),
                        series.metric.unit,
                        series.points.size,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
                MetricPlot(series = series, min = min, max = max)
                TimeAxis(series)
            }
            if (series.missing > 0) {
                // Flagged, not hidden: these receptions are in the session, just without this reading.
                Text(
                    text = stringResource(Res.string.wardrive_graph_missing, series.missing),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** A dot per reading: time across, value up. A dashed line marks zero when it falls inside the range. */
@Composable
private fun MetricPlot(series: MetricSeries, min: Double, max: Double, modifier: Modifier = Modifier) {
    val pointColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val firstTime = series.points.first().time
    val span = (series.points.last().time - firstTime).coerceAtLeast(1L).toFloat()
    // Pad a flat series so its dots sit in the middle instead of on the edge.
    val low = if (max > min) min else min - 1.0
    val high = if (max > min) max else max + 1.0
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(modifier = Modifier.height(GRAPH_HEIGHT), verticalArrangement = Arrangement.SpaceBetween) {
            AxisLabel(NumberFormatter.format(high, 0))
            AxisLabel(NumberFormatter.format(low, 0))
        }
        Canvas(modifier = Modifier.weight(1f).height(GRAPH_HEIGHT)) {
            fun y(value: Double) = (size.height * (1 - (value - low) / (high - low))).toFloat()
            drawLine(gridColor, Offset(0f, 0f), Offset(size.width, 0f))
            drawLine(gridColor, Offset(0f, size.height), Offset(size.width, size.height))
            if (low < 0.0 && high > 0.0) {
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y(0.0)),
                    end = Offset(size.width, y(0.0)),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH, DASH)),
                )
            }
            series.points.forEach { point ->
                val x = size.width * ((point.time - firstTime) / span)
                drawCircle(color = pointColor, radius = POINT_RADIUS, center = Offset(x, y(point.value)))
            }
        }
    }
}

@Composable
private fun TimeAxis(series: MetricSeries) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AxisLabel(DateFormatter.formatTime(series.points.first().time))
        AxisLabel(DateFormatter.formatTime(series.points.last().time))
    }
}

@Composable
private fun AxisLabel(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = color)
}
