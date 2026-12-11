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
@file:OptIn(ExperimentalLayoutApi::class)
@file:Suppress("TooManyFunctions")

package org.meshtastic.feature.node.jencore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.coding_rate
import org.meshtastic.core.resources.frequency_error
import org.meshtastic.core.resources.jencore_channel_sent
import org.meshtastic.core.resources.jencore_channel_unreadable
import org.meshtastic.core.resources.jencore_converted
import org.meshtastic.core.resources.jencore_frame_size
import org.meshtastic.core.resources.jencore_from_to
import org.meshtastic.core.resources.jencore_hash_ambiguous
import org.meshtastic.core.resources.jencore_hide_raw
import org.meshtastic.core.resources.jencore_region
import org.meshtastic.core.resources.jencore_region_name
import org.meshtastic.core.resources.jencore_relay
import org.meshtastic.core.resources.jencore_rnode_frame
import org.meshtastic.core.resources.jencore_show_raw
import org.meshtastic.core.resources.jencore_source_meshcore
import org.meshtastic.core.resources.jencore_source_rnode
import org.meshtastic.core.resources.packets_announce_invalid
import org.meshtastic.core.resources.packets_announce_valid
import org.meshtastic.core.resources.packets_source_meshtastic
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr
import org.meshtastic.core.ui.util.rxSfTierLabel

private const val CODING_RATE_DISPLAY_OFFSET = 4
private const val MILLIS_PER_SECOND = 1000L

@Composable
internal fun sourceLabel(source: PacketSource): String = when (source) {
    PacketSource.CONVERTED -> stringResource(Res.string.jencore_converted)
    PacketSource.MESHCORE -> stringResource(Res.string.jencore_source_meshcore)
    PacketSource.RNODE -> stringResource(Res.string.jencore_source_rnode)
    PacketSource.MESHTASTIC -> stringResource(Res.string.packets_source_meshtastic)
}

/** The colours of a packet's type badge: messages, adverts and routing each get their own. */
@Composable
@ReadOnlyComposable
private fun typeColors(payloadType: Int?): Pair<Color, Color> = when (payloadType) {
    PAYLOAD_GRP_TXT,
    PAYLOAD_TXT_MSG,
    -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer

    PAYLOAD_ADVERT -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer

    null -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurface

    else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
}

@Composable
internal fun PacketCard(
    row: JenCorePacketRow,
    names: MeshCoreHashNames,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth().then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PacketHeader(row)
            PacketContent(row, names)
            if (row.payloadType != null) PacketRoute(row, names)
            PacketMetrics(row)
            row.frameHex?.let { hex -> RawFrame(key = row.key, hex = hex, size = row.frameSize ?: 0) }
        }
    }
}

@Composable
private fun PacketHeader(row: JenCorePacketRow) {
    val (background, content) = typeColors(row.payloadType)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(color = background, contentColor = content, shape = MaterialTheme.shapes.small) {
            Text(
                text = row.typeLabel ?: "RNODE",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(
            text = sourceLabel(row.source),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = DateFormatter.formatDateTime(row.time),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** What the packet says, as far as the app can read it: a message, an advert's name, or who it is between. */
@Composable
private fun PacketContent(row: JenCorePacketRow, names: MeshCoreHashNames) {
    val text = row.groupText
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            text != null -> {
                Text(
                    text = listOfNotNull(text.sender, text.channel).joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                SelectionContainer { Text(text = text.text, style = MaterialTheme.typography.bodyLarge) }
                Text(
                    text =
                    stringResource(
                        Res.string.jencore_channel_sent,
                        DateFormatter.formatDateTime(text.timestamp * MILLIS_PER_SECOND),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            row.convertedText != null ->
                SelectionContainer { Text(text = row.convertedText, style = MaterialTheme.typography.bodyLarge) }

            row.source == PacketSource.MESHTASTIC -> MeshtasticLine(row)

            row.source == PacketSource.RNODE -> ReticulumLine(row)

            row.channelHash != null ->
                Text(
                    text = stringResource(Res.string.jencore_channel_unreadable, formatString("%02X", row.channelHash)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

            row.nodeName != null ->
                Text(
                    text = "${row.nodeName} · ${meshCoreNodeTypeName(row.nodeType)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
        }
        if (row.senderHash != null && row.destinationHash != null && row.nodeName == null) {
            Text(
                text =
                stringResource(
                    Res.string.jencore_from_to,
                    hashWithName(row.senderHash, names),
                    hashWithName(row.destinationHash, names),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** A hash with what it matched: the contact's name, or how many contacts share so short a prefix. */
@Composable
internal fun hashWithName(hashHex: String, names: MeshCoreHashNames): String {
    val match = names.match(hashHex)
    return when {
        match.name != null -> "$hashHex ${match.name}"
        match.count > 1 -> "$hashHex (${stringResource(Res.string.jencore_hash_ambiguous, match.count)})"
        else -> hashHex
    }
}

@Composable
private fun PacketMetrics(row: JenCorePacketRow) {
    val metrics = buildList {
        row.rssi?.let { add("${stringResource(Res.string.rssi)} ${MetricFormatter.rssi(it)}") }
        row.snr?.let { add("${stringResource(Res.string.snr)} ${MetricFormatter.snr(it)}") }
        row.frequencyError?.let { add(stringResource(Res.string.frequency_error, MetricFormatter.frequencyError(it))) }
        row.codingRate?.let { add(stringResource(Res.string.coding_rate, it + CODING_RATE_DISPLAY_OFFSET)) }
        RxSfTier.of(row.sfTier)?.let { add(rxSfTierLabel(it)) }
        row.relayNode?.let { add(stringResource(Res.string.jencore_relay, formatString("0x%04X", it))) }
        row.regionIndex?.let { add(stringResource(Res.string.jencore_region, it)) }
        row.regionName?.let { add(stringResource(Res.string.jencore_region_name, it)) }
    }
    if (metrics.isNotEmpty()) {
        Text(
            text = metrics.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RawFrame(key: String, hex: String, size: Int) {
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.jencore_frame_size, size),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) Res.string.jencore_hide_raw else Res.string.jencore_show_raw))
        }
    }
    if (expanded) {
        SelectionContainer {
            Text(text = hex, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
        }
    }
}

/** One hash of a path, with the contact's name when exactly one contact matches. */
@Composable
internal fun HashChip(hashHex: String, names: MeshCoreHashNames, modifier: Modifier = Modifier) {
    val name = names.nameOf(hashHex)
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text = hashHex, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
            name?.let { Text(text = it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
internal fun PathChips(row: JenCorePacketRow, names: MeshCoreHashNames, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (row.pathTruncated) PathArrow("… →")
        row.path.forEachIndexed { index, hash ->
            if (index > 0) PathArrow("→")
            HashChip(hashHex = hash, names = names)
        }
    }
}

@Composable
private fun PathArrow(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Who a Meshtastic packet is from and to. */
@Composable
private fun MeshtasticLine(row: JenCorePacketRow) {
    val from = row.fromNode?.let(::nodeHex) ?: "?"
    val to = row.toNode?.let(::nodeHex) ?: "?"
    Text(text = "$from → $to", style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
}

/** An announce's name, aspect and checks, or the destination of any other Reticulum packet; red when a check failed. */
@Composable
private fun ReticulumLine(row: JenCorePacketRow) {
    val packet = row.reticulum
    val announce = packet?.announce
    when {
        packet == null ->
            Text(text = stringResource(Res.string.jencore_rnode_frame), style = MaterialTheme.typography.bodyMedium)

        announce != null ->
            Column {
                Text(
                    text = listOfNotNull(announce.displayName, announce.aspect).joinToString(" · ").ifEmpty { "?" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                val valid = announce.signatureValid && announce.destinationValid
                Text(
                    text =
                    stringResource(
                        if (valid) Res.string.packets_announce_valid else Res.string.packets_announce_invalid,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }

        else ->
            Text(
                text =
                listOfNotNull(packet.destinationTypeName, packet.destinationHash?.hex(), packet.contextName)
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
            )
    }
}
