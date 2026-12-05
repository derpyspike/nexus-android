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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.Node
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_packets
import org.meshtastic.core.resources.channel_traffic_percent
import org.meshtastic.feature.node.domain.usecase.NodeChannelTraffic
import org.meshtastic.feature.node.domain.usecase.NodePortTraffic

internal const val PERCENT = 100.0

@Composable
internal fun NodeTrafficRow(nodeStat: NodeChannelTraffic, total: Int) {
    NodeCountRow(node = nodeStat.node, count = nodeStat.count, total = total)
}

@Composable
internal fun NodePortTrafficRow(nodeStat: NodePortTraffic, total: Int) {
    NodeCountRow(node = nodeStat.node, count = nodeStat.count, total = total)
}

@Composable
private fun NodeCountRow(node: Node, count: Int, total: Int) {
    val percent = if (total == 0) 0.0 else count * PERCENT / total
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = nodeLabel(node),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text =
            "${stringResource(Res.string.channel_traffic_packets, count)} · " +
                stringResource(Res.string.channel_traffic_percent, NumberFormatter.format(percent, 1)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
