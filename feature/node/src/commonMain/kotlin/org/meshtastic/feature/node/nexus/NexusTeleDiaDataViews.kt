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
package org.meshtastic.feature.node.nexus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_teledia_damaged
import org.meshtastic.core.resources.nexus_teledia_data
import org.meshtastic.core.resources.nexus_teledia_data_none
import org.meshtastic.core.resources.nexus_teledia_data_note
import org.meshtastic.core.resources.nexus_teledia_day
import org.meshtastic.core.resources.nexus_teledia_message_meta
import org.meshtastic.core.resources.nexus_teledia_missing
import org.meshtastic.core.resources.nexus_teledia_range
import org.meshtastic.core.resources.nexus_teledia_samples
import org.meshtastic.core.resources.nexus_teledia_temp_chip
import org.meshtastic.core.resources.nexus_teledia_temp_sensor
import org.meshtastic.feature.node.model.NexusTeleDiaDay
import org.meshtastic.feature.node.model.NexusTeleDiaMessage
import org.meshtastic.feature.node.model.NexusTeleDiaSample
import org.meshtastic.feature.node.model.NexusTeleDiaSeries

/** How a series' raw value reads: divide by [divisor], show [decimals] places, then [unit]. */
private class SeriesScale(val divisor: Double, val decimals: Int, val unit: String)

private val NexusTeleDiaSeries.scale: SeriesScale
    get() =
        when (this) {
            NexusTeleDiaSeries.TEMP -> SeriesScale(TENTHS, 1, " °C")

            NexusTeleDiaSeries.INA,
            NexusTeleDiaSeries.INA2,
            NexusTeleDiaSeries.INA3,
            -> SeriesScale(TENTHS, 1, " mA")

            NexusTeleDiaSeries.CHUTIL -> SeriesScale(TENTHS, 1, " %")

            NexusTeleDiaSeries.AIRTIME -> SeriesScale(HUNDREDTHS, 2, " %")

            NexusTeleDiaSeries.VOLT,
            NexusTeleDiaSeries.VOLT2,
            NexusTeleDiaSeries.VOLT3,
            -> SeriesScale(THOUSANDTHS, 3, " V")

            NexusTeleDiaSeries.MWH1,
            NexusTeleDiaSeries.MWH2,
            NexusTeleDiaSeries.MWH3,
            -> SeriesScale(1.0, 0, " mWh")
        }

private fun NexusTeleDiaSeries.format(value: Double): String =
    NumberFormatter.format(value / scale.divisor, scale.decimals) + scale.unit

/** `+1`, `-3:30`, or empty for UTC. */
private fun utcOffset(minutes: Int): String {
    if (minutes == 0) return ""
    val sign = if (minutes < 0) "-" else "+"
    val abs = kotlin.math.abs(minutes)
    val rest = abs % MINUTES_PER_HOUR
    return sign + (abs / MINUTES_PER_HOUR) + if (rest == 0) "" else ":" + rest.toString().padStart(2, '0')
}

/** The decoded days, one card per message, under a short note. Incomplete and damaged messages stay, in red. */
internal fun LazyListScope.nexusTeleDiaDataItems(data: List<NexusTeleDiaMessage>) {
    item(key = "teledia-data-head") {
        NexusConfigCard(title = stringResource(Res.string.nexus_teledia_data)) {
            NexusNote(stringResource(Res.string.nexus_teledia_data_note))
            if (data.isEmpty()) NexusNote(stringResource(Res.string.nexus_teledia_data_none))
        }
    }
    items(data, key = { "teledia-data-${it.senderNum}-${it.messageId}-${it.time}" }) { TeleDiaMessageCard(it) }
}

@Composable
private fun TeleDiaMessageCard(message: NexusTeleDiaMessage) {
    NexusConfigCard(title = message.senderName) {
        Text(
            text =
            DateFormatter.formatDateTime(message.time) +
                " · " +
                stringResource(
                    Res.string.nexus_teledia_message_meta,
                    message.messageId.toString(HEX_RADIX).padStart(ID_DIGITS, '0'),
                    message.partCount,
                    message.sizeBytes,
                ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            !message.complete ->
                NexusNote(
                    stringResource(
                        Res.string.nexus_teledia_missing,
                        message.missingParts.joinToString(", ") { (it + 1).toString() },
                        message.partCount,
                    ),
                    error = true,
                )

            message.damaged ->
                NexusNote(stringResource(Res.string.nexus_teledia_damaged, message.partCount), error = true)

            else ->
                message.days.orEmpty().forEachIndexed { index, day ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TeleDiaDayBlock(day)
                }
        }
    }
}

@Composable
private fun TeleDiaDayBlock(day: NexusTeleDiaDay) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(
                Res.string.nexus_teledia_day,
                LocalDate.fromEpochDays(day.dayNumber).toString(),
                utcOffset(day.utcOffsetMinutes),
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        when {
            day.flags and FLAG_SENSOR != 0 -> NexusNote(stringResource(Res.string.nexus_teledia_temp_sensor))
            day.flags and FLAG_CHIP != 0 -> NexusNote(stringResource(Res.string.nexus_teledia_temp_chip))
        }
        day.series.forEach { (series, samples) -> SeriesBlock(series, samples) }
    }
}

@Composable
private fun SeriesBlock(series: NexusTeleDiaSeries, samples: List<NexusTeleDiaSample>) {
    if (samples.isEmpty()) return
    val values = samples.map { it.value }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            series.title() + " · " + stringResource(Res.string.nexus_teledia_samples, samples.size),
            style = MaterialTheme.typography.labelLarge,
        )
        Sparkline(samples, MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth().height(SPARK_HEIGHT.dp))
        Text(
            stringResource(
                Res.string.nexus_teledia_range,
                series.format(values.min().toDouble()),
                series.format(values.average()),
                series.format(values.max().toDouble()),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The day from midnight to midnight left to right, the series' own range bottom to top. */
@Composable
private fun Sparkline(samples: List<NexusTeleDiaSample>, color: Color, modifier: Modifier = Modifier) {
    val guide = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier) {
        val low = samples.minOf { it.value }.toFloat()
        val high = samples.maxOf { it.value }.toFloat()
        val span = (high - low).takeIf { it > 0f } ?: 1f
        fun point(sample: NexusTeleDiaSample) = Offset(
            x = size.width * sample.minute / MINUTES_PER_DAY,
            y = size.height - size.height * (sample.value - low) / span,
        )
        drawLine(guide, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        if (samples.size == 1) {
            drawCircle(color, radius = DOT_RADIUS, center = point(samples.first()))
        } else {
            val path = Path()
            samples.forEachIndexed { index, sample ->
                val p = point(sample)
                if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, color, style = Stroke(width = LINE_WIDTH))
        }
    }
}

private const val TENTHS = 10.0
private const val HUNDREDTHS = 100.0
private const val THOUSANDTHS = 1000.0
private const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 1440f
private const val HEX_RADIX = 16
private const val ID_DIGITS = 4
private const val FLAG_SENSOR = 1
private const val FLAG_CHIP = 2
private const val SPARK_HEIGHT = 36
private const val DOT_RADIUS = 3f
private const val LINE_WIDTH = 2f
