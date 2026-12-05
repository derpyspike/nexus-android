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
package org.meshtastic.feature.node.jencore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.model.meshCorePayloadName
import org.meshtastic.core.repository.JenCoreRawRepository
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_heard_direct
import org.meshtastic.core.resources.jencore_stats_activity
import org.meshtastic.core.resources.jencore_stats_activity_end
import org.meshtastic.core.resources.jencore_stats_activity_peak
import org.meshtastic.core.resources.jencore_stats_activity_start
import org.meshtastic.core.resources.jencore_stats_bar_value
import org.meshtastic.core.resources.jencore_stats_by_channel
import org.meshtastic.core.resources.jencore_stats_by_hash_size
import org.meshtastic.core.resources.jencore_stats_by_hops
import org.meshtastic.core.resources.jencore_stats_by_route
import org.meshtastic.core.resources.jencore_stats_by_sf
import org.meshtastic.core.resources.jencore_stats_by_source
import org.meshtastic.core.resources.jencore_stats_by_type
import org.meshtastic.core.resources.jencore_stats_hops_more
import org.meshtastic.core.resources.jencore_stats_note
import org.meshtastic.core.resources.jencore_stats_packets
import org.meshtastic.core.resources.jencore_stats_rate
import org.meshtastic.core.resources.jencore_stats_readable
import org.meshtastic.core.resources.jencore_stats_repeaters
import org.meshtastic.core.resources.jencore_stats_senders
import org.meshtastic.core.resources.jencore_stats_span
import org.meshtastic.core.resources.jencore_trace_bytes
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr
import org.meshtastic.core.ui.util.rxSfTierLabel
import kotlin.math.roundToInt

private const val PERCENT = 100

@Composable
internal fun PacketStats(stats: JenCoreTrafficStats, names: MeshCoreHashNames) {
    val breakdowns =
        listOf(
            stringResource(Res.string.jencore_stats_by_type) to
                stats.byType.map { meshCorePayloadName(it.key) to it.count },
            stringResource(Res.string.jencore_stats_by_channel) to stats.byChannel.map { it.key to it.count },
            stringResource(Res.string.jencore_stats_by_hops) to stats.byHops.map { hopBucketLabel(it.key) to it.count },
            stringResource(Res.string.jencore_stats_repeaters) to
                stats.topRepeaters.map { hashWithName(it.key, names) to it.count },
            stringResource(Res.string.jencore_stats_senders) to stats.topSenders.map { it.key to it.count },
            stringResource(Res.string.jencore_stats_by_route) to stats.byRoute.map { routeLabel(it.key) to it.count },
            stringResource(Res.string.jencore_stats_by_hash_size) to
                stats.byHashSize.map { stringResource(Res.string.jencore_trace_bytes, it.key) to it.count },
            stringResource(Res.string.jencore_stats_by_sf) to stats.bySfTier.map { sfTierLabel(it.key) to it.count },
            stringResource(Res.string.jencore_stats_by_source) to
                stats.bySource.map { sourceLabel(it.key) to it.count },
        )
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { SummaryCard(stats) }
        item { ActivityCard(stats.activity) }
        breakdowns.forEach { (title, bars) ->
            if (bars.isNotEmpty()) item(key = title) { BreakdownCard(title = title, bars = bars) }
        }
        item {
            Text(
                text =
                stringResource(
                    Res.string.jencore_stats_note,
                    JenCoreRawRepository.DEFAULT_LIMIT,
                    MeshLogRepository.DEFAULT_MAX_LOGS,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(4.dp),
            )
        }
    }
}

@Composable
private fun hopBucketLabel(hops: Int): String = when {
    hops == 0 -> stringResource(Res.string.jencore_heard_direct)
    hops >= MAX_HOP_BUCKET -> stringResource(Res.string.jencore_stats_hops_more, hops)
    else -> hops.toString()
}

@Composable private fun sfTierLabel(raw: Int): String = RxSfTier.of(raw)?.let { rxSfTierLabel(it) } ?: raw.toString()

@Composable
private fun StatsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun SummaryCard(stats: JenCoreTrafficStats) {
    val lines = buildList {
        if (stats.oldest != null && stats.newest != null) {
            add(
                stringResource(
                    Res.string.jencore_stats_span,
                    DateFormatter.formatDateTime(stats.oldest),
                    DateFormatter.formatDateTime(stats.newest),
                ),
            )
        }
        stats.perHour?.let { add(stringResource(Res.string.jencore_stats_rate, NumberFormatter.format(it, 1))) }
        val signal =
            listOfNotNull(
                stats.averageRssi?.let {
                    "${stringResource(Res.string.rssi)} ⌀ ${MetricFormatter.rssi(it.roundToInt())}"
                },
                stats.averageSnr?.let { "${stringResource(Res.string.snr)} ⌀ ${MetricFormatter.snr(it.toFloat())}" },
            )
        if (signal.isNotEmpty()) add(signal.joinToString(" · "))
        if (stats.groupTexts > 0) {
            add(stringResource(Res.string.jencore_stats_readable, stats.groupTextsDecoded, stats.groupTexts))
        }
    }
    StatsCard(title = stringResource(Res.string.jencore_stats_packets, stats.total)) {
        lines.forEach { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** One bar per hour, oldest on the left, scaled to the busiest hour. */
@Composable
private fun ActivityCard(activity: List<Int>) {
    val peak = activity.maxOrNull() ?: 0
    StatsCard(title = stringResource(Res.string.jencore_stats_activity)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            activity.forEach { count ->
                // An hour with packets keeps a visible sliver even next to a much busier one.
                val fraction = if (peak == 0 || count == 0) 0f else (count.toFloat() / peak).coerceAtLeast(MIN_BAR)
                Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        modifier =
                        Modifier.fillMaxWidth()
                            .fillMaxHeight(fraction)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AxisLabel(stringResource(Res.string.jencore_stats_activity_start))
            AxisLabel(stringResource(Res.string.jencore_stats_activity_peak, peak))
            AxisLabel(stringResource(Res.string.jencore_stats_activity_end))
        }
    }
}

@Composable
private fun AxisLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Bars are scaled to the largest entry; the percentage is each entry's share of the card's total. */
@Composable
private fun BreakdownCard(title: String, bars: List<Pair<String, Int>>) {
    val largest = bars.maxOf { it.second }.coerceAtLeast(1)
    val sum = bars.sumOf { it.second }.coerceAtLeast(1)
    StatsCard(title = title) {
        bars.forEach { (label, count) ->
            val percent = "${(count * PERCENT.toDouble() / sum).roundToInt()} %"
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(Res.string.jencore_stats_bar_value, count, percent),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier =
                    Modifier.fillMaxWidth()
                        .height(6.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Box(
                        modifier =
                        Modifier.fillMaxWidth(count.toFloat() / largest)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

private const val MIN_BAR = 0.06f
