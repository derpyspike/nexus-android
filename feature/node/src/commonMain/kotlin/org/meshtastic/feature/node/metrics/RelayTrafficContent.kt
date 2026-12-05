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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_packets
import org.meshtastic.core.resources.jencore_last_heard
import org.meshtastic.core.resources.relay_collisions_note
import org.meshtastic.core.resources.relay_collisions_title
import org.meshtastic.core.resources.relay_stats_avg_range
import org.meshtastic.core.resources.relay_stats_candidate_direct
import org.meshtastic.core.resources.relay_stats_candidates
import org.meshtastic.core.resources.relay_stats_direct_relayed
import org.meshtastic.core.resources.relay_stats_empty
import org.meshtastic.core.resources.relay_stats_explainer
import org.meshtastic.core.resources.relay_stats_freq_error
import org.meshtastic.core.resources.relay_stats_more_candidates
import org.meshtastic.core.resources.relay_stats_no_candidates
import org.meshtastic.core.resources.relay_stats_share
import org.meshtastic.core.resources.relay_stats_total
import org.meshtastic.core.resources.relay_stats_unknown_node
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr
import org.meshtastic.core.ui.component.EmptyState
import org.meshtastic.core.ui.icon.Chart
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.feature.node.domain.usecase.RelayCandidate
import org.meshtastic.feature.node.domain.usecase.RelayStat
import org.meshtastic.feature.node.domain.usecase.RelayStats
import org.meshtastic.feature.node.model.RelayCollision
import org.meshtastic.feature.node.model.TimeFrame

/** Candidates listed on a collapsed card; the rest appear when it is expanded. */
private const val COLLAPSED_CANDIDATES = 2
private const val FULL_SHARE = 100f
private const val RELAY_BYTE_MASK = 0xFF

@Composable
internal fun RelayTrafficContent(
    stats: RelayStats,
    collisions: List<RelayCollision>,
    timeFrame: TimeFrame,
    onTimeFrame: (TimeFrame) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf<Set<Int>>(emptySet()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "window") {
            TimeFrameSelector(
                selectedTimeFrame = timeFrame,
                availableTimeFrames = RelayStatsViewModel.TIME_FRAMES,
                onTimeFrameSelected = onTimeFrame,
            )
        }
        if (collisions.isNotEmpty()) item(key = "collisions") { RelayCollisionsCard(collisions) }
        if (stats.relays.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = MeshtasticIcons.Chart,
                    title = stringResource(Res.string.relay_stats_empty),
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = stringResource(Res.string.relay_stats_explainer),
                )
            }
            return@LazyColumn
        }
        item(key = "summary") { RelaySummary(stats) }
        items(stats.relays, key = { it.traffic.relayNode }) { stat ->
            val key = stat.traffic.relayNode
            RelayStatCard(
                stat = stat,
                expanded = key in expanded,
                onClick = { expanded = if (key in expanded) expanded - key else expanded + key },
            )
        }
    }
}

@Composable
private fun RelaySummary(stats: RelayStats) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PieCard(stats.relays.map { TrafficSlice(relayTitle(it), it.traffic.count) })
        Text(
            text = stringResource(Res.string.relay_stats_total, stats.total),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(
            text = stringResource(Res.string.relay_stats_explainer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun relayByteLabel(relayNode: Int): String = formatString("0x%02X", relayNode and RELAY_BYTE_MASK)

/** "0xAB · Best guess" when a candidate exists, the bare byte otherwise. */
private fun relayTitle(stat: RelayStat): String {
    val byte = relayByteLabel(stat.traffic.relayNode)
    return stat.candidates.firstOrNull()?.let { "$byte · ${nodeLabel(it.node)}" } ?: byte
}

@Composable
private fun RelayStatCard(stat: RelayStat, expanded: Boolean, onClick: () -> Unit) {
    val traffic = stat.traffic
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = relayByteLabel(traffic.relayNode),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text =
                    stat.candidates.firstOrNull()?.let { nodeLabel(it.node) }
                        ?: stringResource(Res.string.relay_stats_unknown_node),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(Res.string.channel_traffic_packets, traffic.count),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            LinearProgressIndicator(
                progress = { (stat.percent.toFloat() / FULL_SHARE).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            )
            Text(
                text =
                stringResource(Res.string.relay_stats_share, NumberFormatter.format(stat.percent, 1)) +
                    " · " +
                    stringResource(
                        Res.string.relay_stats_direct_relayed,
                        traffic.directCount,
                        traffic.count - traffic.directCount,
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SignalLines(stat)
            Text(
                text =
                stringResource(Res.string.jencore_last_heard) +
                    " " +
                    DateFormatter.formatRelativeTime(traffic.lastHeard),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CandidateLines(stat.candidates, expanded)
        }
    }
}

@Composable
private fun SignalLines(stat: RelayStat) {
    val traffic = stat.traffic
    traffic.avgRssi?.let { avg ->
        MetricLine(
            label = stringResource(Res.string.rssi),
            average = MetricFormatter.rssi(avg.toInt()),
            min = MetricFormatter.rssi(traffic.minRssi),
            max = MetricFormatter.rssi(traffic.maxRssi),
        )
    }
    traffic.avgSnr?.let { avg ->
        MetricLine(
            label = stringResource(Res.string.snr),
            average = MetricFormatter.snr(avg.toFloat()),
            min = MetricFormatter.snr(traffic.minSnr),
            max = MetricFormatter.snr(traffic.maxSnr),
        )
    }
    traffic.avgFrequencyError?.let { avg ->
        MetricLine(
            label = stringResource(Res.string.relay_stats_freq_error),
            average = MetricFormatter.frequencyError(avg.toFloat()),
            min = MetricFormatter.frequencyError(traffic.minFrequencyError),
            max = MetricFormatter.frequencyError(traffic.maxFrequencyError),
        )
    }
}

@Composable
private fun MetricLine(label: String, average: String, min: String, max: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(
            text = stringResource(Res.string.relay_stats_avg_range, average, min, max),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CandidateLines(candidates: List<RelayCandidate>, expanded: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (candidates.isEmpty()) {
            Text(
                text = stringResource(Res.string.relay_stats_no_candidates),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Text(
            text = stringResource(Res.string.relay_stats_candidates),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val shown = if (expanded) candidates else candidates.take(COLLAPSED_CANDIDATES)
        shown.forEach { candidate ->
            val name = "${nodeLabel(candidate.node)} (${candidate.node.user.id})"
            Text(
                text =
                if (candidate.directCount > 0) {
                    stringResource(Res.string.relay_stats_candidate_direct, name, candidate.directCount)
                } else {
                    name
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!expanded && candidates.size > shown.size) {
            Text(
                text = stringResource(Res.string.relay_stats_more_candidates, candidates.size - shown.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** The relay bytes several known nodes share, folded away until asked for. */
@Composable
private fun RelayCollisionsCard(collisions: List<RelayCollision>) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(
        onClick = { open = !open },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(Res.string.relay_collisions_title, collisions.size),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = stringResource(Res.string.relay_collisions_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (open) {
                collisions.forEach { collision ->
                    Text(
                        text = "${relayByteLabel(collision.byte)} · ${collision.nodes.size}",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        text =
                        collision.nodes.joinToString(", ") { node ->
                            "${node.effectiveLongName} (${NodeAddress.numToDefaultId(node.num)})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
