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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.nowSeconds
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.packetCountToday
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_empty
import org.meshtastic.core.resources.channel_traffic_packets
import org.meshtastic.core.resources.channel_traffic_percent
import org.meshtastic.core.resources.node_packet_today
import org.meshtastic.core.ui.component.EmptyState
import org.meshtastic.core.ui.component.FirmwareVersionBadge
import org.meshtastic.core.ui.icon.Chart
import org.meshtastic.core.ui.icon.MeshtasticIcons

@Composable
internal fun NodeTrafficStatsContent(nodes: List<Node>) {
    if (nodes.isEmpty()) {
        EmptyState(
            icon = MeshtasticIcons.Chart,
            title = stringResource(Res.string.channel_traffic_empty),
            modifier = Modifier.fillMaxSize(),
        )
        return
    }
    val total = nodes.sumOf { it.packetCount }.coerceAtLeast(1)
    val slices = nodes.map { node ->
        TrafficSlice(nodeLabel(node), node.packetCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "pie") { PieCard(slices) }
        items(nodes, key = { it.num }) { node ->
            NodeTrafficStatCard(node = node, total = total)
        }
    }
}

@Composable
private fun NodeTrafficStatCard(node: Node, total: Long) {
    val percent = node.packetCount * PERCENT / total
    val today = node.packetCountToday(nowSeconds.toInt())
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = nodeLabel(node),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = NodeAddress.numToDefaultId(node.num),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FirmwareVersionBadge(
                            firmwareVersion = node.metadata?.firmware_version,
                            isCanonicalNum = node.hasCanonicalNum,
                        )
                    }
                }
                Text(
                    text =
                    stringResource(
                        Res.string.channel_traffic_packets,
                        node.packetCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(
                text =
                "${stringResource(Res.string.node_packet_today, today)} · " +
                    stringResource(Res.string.channel_traffic_percent, NumberFormatter.format(percent, 1)),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
