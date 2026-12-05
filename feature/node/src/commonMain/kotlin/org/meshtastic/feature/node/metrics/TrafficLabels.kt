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

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.Node
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_decrypted
import org.meshtastic.core.resources.channel_traffic_encrypted
import org.meshtastic.core.resources.channel_traffic_named
import org.meshtastic.feature.node.domain.usecase.ChannelTrafficStat
import org.meshtastic.proto.PortNum

@Composable
internal fun channelLabel(stat: ChannelTrafficStat): String = if (stat.encrypted) {
    stringResource(Res.string.channel_traffic_encrypted, formatString("%02X", stat.channel))
} else {
    stat.channelName?.let { stringResource(Res.string.channel_traffic_named, it, stat.channel) }
        ?: stringResource(Res.string.channel_traffic_decrypted, stat.channel)
}

internal fun portName(portNum: Int): String =
    PortNum.entries.firstOrNull { it.value == portNum }?.name ?: formatString("Port 0x%02X", portNum)

internal fun portDistributionLabel(portNum: Int): String = "${portName(portNum)} ($portNum)"

internal fun nodeLabel(node: Node): String =
    node.user.long_name.ifBlank { node.user.short_name.ifBlank { node.user.id } }
