/*
 * Copyright (c) 2026 Meshtastic LLC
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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import okio.ByteString.Companion.decodeHex
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.JenCoreMetadata
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.core.model.jenCoreMetadata
import org.meshtastic.core.model.meshCorePayloadName
import org.meshtastic.core.model.meshCoreRouteName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.coding_rate
import org.meshtastic.core.resources.frequency_error
import org.meshtastic.core.resources.jencore_channel_hash
import org.meshtastic.core.resources.jencore_converted
import org.meshtastic.core.resources.jencore_destination
import org.meshtastic.core.resources.jencore_frame_size
import org.meshtastic.core.resources.jencore_hide_raw
import org.meshtastic.core.resources.jencore_no_packets
import org.meshtastic.core.resources.jencore_path_label
import org.meshtastic.core.resources.jencore_payload_label
import org.meshtastic.core.resources.jencore_raw
import org.meshtastic.core.resources.jencore_relay
import org.meshtastic.core.resources.jencore_route
import org.meshtastic.core.resources.jencore_sender
import org.meshtastic.core.resources.jencore_show_raw
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr

private const val CODING_RATE_DISPLAY_OFFSET = 4

@Composable
internal fun PacketLogTab(entries: List<JenCorePacketLogEntry>) {
    if (entries.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(Res.string.jencore_no_packets),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries, key = { entryKey(it) }) { entry ->
            when (entry) {
                is JenCorePacketLogEntry.Converted -> ConvertedPacketCard(entry.log)
                is JenCorePacketLogEntry.Raw -> RawPacketCard(entry.packet)
            }
        }
    }
}

@Composable
private fun ConvertedPacketCard(log: MeshLog) {
    val meta =
        log.jenCoreFlags?.let { flags ->
            jenCoreMetadata(flags, log.jenCoreRelayNode, log.jenCorePath?.decodeHex())
        }
    val details = buildList {
        meta?.let {
            add(stringResource(Res.string.jencore_payload_label) + " " + meshCorePayloadName(it.payloadCode))
            add(stringResource(Res.string.jencore_route) + " " + it.routeType.name.lowercase())
            it.regionIndex?.let { region -> add("region $region") }
            if (it.pathHops > 0) add(stringResource(Res.string.jencore_path_label) + " " + pathText(it))
        }
    }
    PacketCardShell(
        title = DateFormatter.formatDateTime(log.received_date),
        badge = stringResource(Res.string.jencore_converted),
    ) {
        if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        val relay = meta?.relayNode?.takeIf { it != 0 }?.let { formatString("0x%04X", it) } ?: meta?.relayHash?.hex()
        relay?.let { Text(stringResource(Res.string.jencore_relay, it), style = MaterialTheme.typography.bodySmall) }
        MetricLine(log.rssi, log.snr, log.frequencyError, log.codingRate)
    }
}

@Composable
private fun RawPacketCard(packet: RawTunnelPacket) {
    val info = packet.meshCore
    var expanded by rememberSaveable(packet.uuid) { mutableStateOf(false) }
    val details = buildList {
        if (info != null) {
            add(stringResource(Res.string.jencore_payload_label) + " " + meshCorePayloadName(info.payloadType))
            add(stringResource(Res.string.jencore_route) + " " + meshCoreRouteName(info.routeType))
            if (info.pathHashes.isNotEmpty()) add(stringResource(Res.string.jencore_path_label) + " " + info.pathHex)
            info.senderHash?.let { add(stringResource(Res.string.jencore_sender) + " " + it.hex()) }
            info.destinationHash?.let { add(stringResource(Res.string.jencore_destination) + " " + it.hex()) }
            info.channelHash?.let {
                add(stringResource(Res.string.jencore_channel_hash) + " " + formatString("0x%02X", it))
            }
            info.nodeName?.let { add(it) }
        } else {
            add("RNode / Reticulum payload")
        }
    }
    PacketCardShell(
        title = DateFormatter.formatDateTime(packet.receivedDate),
        badge = "${stringResource(Res.string.jencore_raw)} ${packet.kind.name}",
    ) {
        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        MetricLine(packet.rssi, packet.snr, packet.frequencyError, packet.codingRate)
        Text(
            text = stringResource(Res.string.jencore_frame_size, packet.frame.size),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) Res.string.jencore_hide_raw else Res.string.jencore_show_raw))
        }
        if (expanded) {
            SelectionContainer {
                Text(
                    text = packet.frame.hex(),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun PacketCardShell(title: String, badge: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            content()
        }
    }
}

@Composable
private fun MetricLine(rssi: Int?, snr: Float?, frequencyError: Float?, codingRate: Int?) {
    val metrics = buildList {
        rssi?.let { add("${stringResource(Res.string.rssi)} ${MetricFormatter.rssi(it)}") }
        snr?.let { add("${stringResource(Res.string.snr)} ${MetricFormatter.snr(it)}") }
        frequencyError?.let { add(stringResource(Res.string.frequency_error, MetricFormatter.frequencyError(it))) }
        codingRate?.let { add(stringResource(Res.string.coding_rate, it + CODING_RATE_DISPLAY_OFFSET)) }
    }
    if (metrics.isNotEmpty()) {
        Text(
            text = metrics.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun pathText(meta: JenCoreMetadata): String {
    val prefix = if (meta.pathTruncated) "… " else ""
    return prefix + meta.hashes().joinToString(" ") { it.hex() }
}

private fun entryKey(entry: JenCorePacketLogEntry): String = when (entry) {
    is JenCorePacketLogEntry.Converted -> "converted:${entry.log.uuid}"
    is JenCorePacketLogEntry.Raw -> "raw:${entry.packet.uuid}"
}
