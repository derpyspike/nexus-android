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
package org.meshtastic.feature.node.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_packets
import org.meshtastic.core.resources.node_traffic_channels
import org.meshtastic.core.resources.node_traffic_port
import org.meshtastic.core.resources.node_traffic_ports
import org.meshtastic.core.resources.node_traffic_title
import org.meshtastic.core.resources.node_traffic_today
import org.meshtastic.core.resources.node_traffic_total
import org.meshtastic.core.resources.unknown
import org.meshtastic.feature.node.component.SectionCard
import org.meshtastic.feature.node.domain.usecase.NodeTrafficStats
import org.meshtastic.feature.node.metrics.TrafficPieChart
import org.meshtastic.feature.node.metrics.TrafficSlice
import org.meshtastic.feature.node.metrics.channelLabel
import org.meshtastic.feature.node.metrics.portDistributionLabel
import org.meshtastic.feature.node.metrics.portName

@Composable
internal fun NodeTrafficSection(stats: NodeTrafficStats, modifier: Modifier = Modifier) {
    SectionCard(title = Res.string.node_traffic_title, modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = stringResource(Res.string.node_traffic_total, stats.total.toInt()),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(Res.string.node_traffic_today, stats.today),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (stats.ports.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.node_traffic_ports),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                val portSlices =
                    stats.ports.entries
                        .sortedByDescending { it.value }
                        .map { (port, count) -> TrafficSlice(portDistributionLabel(port), count) }
                TrafficPieChart(slices = portSlices, modifier = Modifier.padding(bottom = 8.dp))
                stats.ports.entries
                    .sortedByDescending { it.value }
                    .forEach { (port, count) ->
                        StatRow(
                            label = stringResource(Res.string.node_traffic_port, portName(port)),
                            count = count,
                        )
                    }
            }

            if (stats.channels.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.node_traffic_channels),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                TrafficPieChart(
                    slices = stats.channels.map { channel -> TrafficSlice(channelLabel(channel), channel.total) },
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                stats.channels
                    .sortedByDescending { it.total }
                    .forEach { channel ->
                        StatRow(label = channelLabel(channel), count = channel.total)
                    }
            }

            if (stats.ports.isEmpty() && stats.channels.isEmpty()) {
                Text(
                    text = stringResource(Res.string.unknown),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatRow(label: String, count: Int) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            text = stringResource(Res.string.channel_traffic_packets, count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
