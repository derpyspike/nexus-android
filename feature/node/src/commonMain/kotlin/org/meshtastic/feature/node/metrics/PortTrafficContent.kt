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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_empty
import org.meshtastic.core.resources.channel_traffic_packets
import org.meshtastic.core.resources.channel_traffic_percent
import org.meshtastic.core.resources.node_traffic_port
import org.meshtastic.core.resources.port_traffic_decrypted_only
import org.meshtastic.core.ui.component.EmptyState
import org.meshtastic.core.ui.icon.Chart
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.feature.node.domain.usecase.PortTrafficStat

@Composable
internal fun PortTrafficContent(stats: List<PortTrafficStat>) {
    if (stats.isEmpty()) {
        EmptyState(
            icon = MeshtasticIcons.Chart,
            title = stringResource(Res.string.channel_traffic_empty),
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    val total = stats.sumOf { it.total }.coerceAtLeast(1)
    var expanded by rememberSaveable { mutableStateOf<Set<Int>>(emptySet()) }
    val slices = stats.map { stat -> TrafficSlice(portDistributionLabel(stat.portNum), stat.total) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "pie") { PieCard(slices) }
        item(key = "decrypted-note") {
            Text(
                text = stringResource(Res.string.port_traffic_decrypted_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        items(stats, key = { it.portNum }) { stat ->
            PortStatCard(
                stat = stat,
                total = total,
                expanded = stat.portNum in expanded,
                onClick = {
                    expanded = if (stat.portNum in expanded) expanded - stat.portNum else expanded + stat.portNum
                },
            )
        }
    }
}

@Composable
private fun PortStatCard(stat: PortTrafficStat, total: Int, expanded: Boolean, onClick: () -> Unit) {
    val percent = stat.total * PERCENT / total
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = portName(stat.portNum),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(Res.string.node_traffic_port, stat.portNum),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(Res.string.channel_traffic_packets, stat.total),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(
                text = stringResource(Res.string.channel_traffic_percent, NumberFormatter.format(percent, 1)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (expanded) {
                stat.nodes.forEach { nodeStat -> NodePortTrafficRow(nodeStat, stat.total) }
            }
        }
    }
}
