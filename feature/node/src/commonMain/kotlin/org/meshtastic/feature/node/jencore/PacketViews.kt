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
@file:Suppress("MagicNumber")

package org.meshtastic.feature.node.jencore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import okio.ByteString
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.close
import org.meshtastic.core.resources.packets_col_cr
import org.meshtastic.core.resources.packets_col_freq_err
import org.meshtastic.core.resources.packets_col_from
import org.meshtastic.core.resources.packets_col_hash
import org.meshtastic.core.resources.packets_col_hops
import org.meshtastic.core.resources.packets_col_proto
import org.meshtastic.core.resources.packets_col_rssi
import org.meshtastic.core.resources.packets_col_sf
import org.meshtastic.core.resources.packets_col_size
import org.meshtastic.core.resources.packets_col_snr
import org.meshtastic.core.resources.packets_col_time
import org.meshtastic.core.resources.packets_col_to
import org.meshtastic.core.resources.packets_col_type
import org.meshtastic.core.resources.packets_fields
import org.meshtastic.core.resources.packets_hex
import org.meshtastic.core.resources.packets_no_bytes

private const val BYTES_PER_LINE = 8
private const val CODING_RATE_OFFSET = 4
private const val DIALOG_LIST_HEIGHT = 520

/** The sender, as names or hashes allow: a Meshtastic node, an advert or channel sender, or a MeshCore hash. */
internal fun JenCorePacketRow.fromText(names: MeshCoreHashNames): String = fromNode?.let(::nodeHex)
    ?: senderName
    ?: senderHash?.let { names.nameOf(it) ?: it }
    ?: lastRepeater?.let { names.nameOf(it) ?: it }
    ?: "–"

/** The receiver: a Meshtastic node, a MeshCore hash or channel, or a Reticulum destination. */
internal fun JenCorePacketRow.toText(names: MeshCoreHashNames): String = toNode?.let(::nodeHex)
    ?: groupText?.channel
    ?: destinationHash?.let { names.nameOf(it) ?: it.take(DESTINATION_CHARS) }
    ?: channelHash?.let { "#" + it.toString(HEX_RADIX).padStart(2, '0') }
    ?: "–"

private const val DESTINATION_CHARS = 8
private const val HEX_RADIX = 16

@Composable
internal fun protocolShort(source: PacketSource): String = when (source) {
    PacketSource.MESHTASTIC -> "MT"
    PacketSource.MESHCORE -> "MC"
    PacketSource.CONVERTED -> "MC*"
    PacketSource.RNODE -> "RNS"
}

/** One line per packet: time, protocol, type, from → to, signal. */
@Composable
internal fun CompactPacketRow(row: JenCorePacketRow, names: MeshCoreHashNames, onOpen: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            DateFormatter.formatTime(row.time),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
        )
        Text(
            protocolShort(row.source),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(row.typeLabel ?: "?", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Text(
            text =
            "${row.fromText(names)} → ${row.toText(names)}" +
                (row.groupText?.text ?: row.convertedText)?.let { ": $it" }.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            listOfNotNull(
                row.rssi?.let { "$it" },
                row.snr?.let { MetricFormatter.snr(it) },
                row.frequencyError?.let { MetricFormatter.frequencyError(it) },
                row.codingRate?.let { "4/${it + CODING_RATE_OFFSET}" },
                RxSfTier.of(row.sfTier)?.compactLabel,
            )
                .joinToString(" "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The columns of the table, with how each sorts. */
enum class PacketColumn(val width: Int) {
    TIME(64),
    PROTO(44),
    TYPE(120),
    FROM(110),
    TO(110),
    HOPS(44),
    RSSI(52),
    SNR(56),
    FREQ_ERR(72),
    CR(40),
    SF(72),
    HASH(40),
    SIZE(48),
}

internal fun List<JenCorePacketRow>.sortedBy(column: PacketColumn, descending: Boolean): List<JenCorePacketRow> {
    val sorted =
        when (column) {
            PacketColumn.TIME -> sortedBy { it.time }
            PacketColumn.PROTO -> sortedBy { it.source.ordinal }
            PacketColumn.TYPE -> sortedBy { it.typeLabel.orEmpty() }
            PacketColumn.FROM -> sortedBy { it.fromNode ?: 0 }
            PacketColumn.TO -> sortedBy { it.toNode ?: 0 }
            PacketColumn.HOPS -> sortedBy { it.hopCount ?: -1 }
            PacketColumn.RSSI -> sortedBy { it.rssi ?: Int.MIN_VALUE }
            PacketColumn.SNR -> sortedBy { it.snr ?: Float.NEGATIVE_INFINITY }
            PacketColumn.FREQ_ERR -> sortedBy { it.frequencyError ?: Float.NEGATIVE_INFINITY }
            PacketColumn.CR -> sortedBy { it.codingRate ?: -1 }
            PacketColumn.SF -> sortedBy { it.sfTier ?: -1 }
            PacketColumn.HASH -> sortedBy { it.hashSize ?: -1 }
            PacketColumn.SIZE -> sortedBy { it.frameSize ?: 0 }
        }
    return if (descending) sorted.asReversed() else sorted
}

@Composable
private fun columnTitle(column: PacketColumn): String = stringResource(
    when (column) {
        PacketColumn.TIME -> Res.string.packets_col_time
        PacketColumn.PROTO -> Res.string.packets_col_proto
        PacketColumn.TYPE -> Res.string.packets_col_type
        PacketColumn.FROM -> Res.string.packets_col_from
        PacketColumn.TO -> Res.string.packets_col_to
        PacketColumn.HOPS -> Res.string.packets_col_hops
        PacketColumn.RSSI -> Res.string.packets_col_rssi
        PacketColumn.SNR -> Res.string.packets_col_snr
        PacketColumn.FREQ_ERR -> Res.string.packets_col_freq_err
        PacketColumn.CR -> Res.string.packets_col_cr
        PacketColumn.SF -> Res.string.packets_col_sf
        PacketColumn.HASH -> Res.string.packets_col_hash
        PacketColumn.SIZE -> Res.string.packets_col_size
    },
)

/** A sortable table: tap a header to sort by it, again to flip the order. Scrolls sideways on narrow screens. */
@Composable
internal fun PacketTable(rows: List<JenCorePacketRow>, names: MeshCoreHashNames, onOpen: (JenCorePacketRow) -> Unit) {
    var column by remember { mutableStateOf(PacketColumn.TIME) }
    var descending by remember { mutableStateOf(true) }
    val sorted = remember(rows, column, descending) { rows.sortedBy(column, descending) }
    val scroll = rememberScrollState()
    Column(modifier = Modifier.fillMaxSize().horizontalScroll(scroll)) {
        Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 6.dp)) {
            PacketColumn.entries.forEach { c ->
                val arrow = if (c == column) (if (descending) " ▼" else " ▲") else ""
                Cell(
                    text = columnTitle(c) + arrow,
                    width = c.width.dp,
                    bold = true,
                    modifier =
                    Modifier.clickable {
                        if (c == column) descending = !descending else column = c
                    },
                )
            }
        }
        LazyColumn(modifier = Modifier.width(PacketColumn.entries.sumOf { it.width }.dp + 8.dp)) {
            items(sorted, key = { it.key }) { row ->
                Row(modifier = Modifier.clickable { onOpen(row) }.padding(vertical = 3.dp)) {
                    Cell(DateFormatter.formatTime(row.time), PacketColumn.TIME.width.dp)
                    Cell(protocolShort(row.source), PacketColumn.PROTO.width.dp)
                    Cell(row.typeLabel ?: "?", PacketColumn.TYPE.width.dp, bold = true)
                    Cell(row.fromText(names), PacketColumn.FROM.width.dp)
                    Cell(row.toText(names), PacketColumn.TO.width.dp)
                    Cell(row.hopCount?.toString() ?: "–", PacketColumn.HOPS.width.dp)
                    Cell(row.rssi?.toString() ?: "–", PacketColumn.RSSI.width.dp)
                    Cell(row.snr?.let { MetricFormatter.snr(it) } ?: "–", PacketColumn.SNR.width.dp)
                    Cell(
                        row.frequencyError?.let { MetricFormatter.frequencyError(it) } ?: "–",
                        PacketColumn.FREQ_ERR.width.dp,
                    )
                    Cell(row.codingRate?.let { "4/${it + CODING_RATE_OFFSET}" } ?: "–", PacketColumn.CR.width.dp)
                    Cell(RxSfTier.of(row.sfTier)?.compactLabel ?: "–", PacketColumn.SF.width.dp)
                    Cell(row.hashSize?.toString() ?: "–", PacketColumn.HASH.width.dp)
                    Cell(row.frameSize?.toString() ?: "–", PacketColumn.SIZE.width.dp)
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Cell(text: String, width: Dp, modifier: Modifier = Modifier, bold: Boolean = false) {
    Text(
        text = text,
        modifier = modifier.width(width).padding(horizontal = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = FontFamily.Monospace,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Every field of [row]; tapping one with bytes lights them up in the hex dump below. */
@Composable
internal fun PacketDetailDialog(row: JenCorePacketRow, onDismiss: () -> Unit) {
    val fields = remember(row) { packetFields(row) }
    val bytes = remember(row) { row.frameBytes() }
    var selected by remember(row) { mutableStateOf<PacketField?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${row.typeLabel ?: "?"} · ${sourceLabel(row.source)}") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = DIALOG_LIST_HEIGHT.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(stringResource(Res.string.packets_fields), style = MaterialTheme.typography.labelLarge)
                fields.forEach { field ->
                    FieldLine(
                        field = field,
                        selected = field == selected,
                        onClick = { selected = field.takeIf { it.offset != null } },
                    )
                }
                Text(stringResource(Res.string.packets_hex), style = MaterialTheme.typography.labelLarge)
                if (bytes == null || bytes.size == 0) {
                    Text(stringResource(Res.string.packets_no_bytes), style = MaterialTheme.typography.bodySmall)
                } else {
                    SelectionContainer {
                        Text(
                            text = hexDump(bytes, selected, MaterialTheme.colorScheme.tertiaryContainer),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}

@Composable
private fun FieldLine(field: PacketField, selected: Boolean, onClick: () -> Unit) {
    val background = if (selected) MaterialTheme.colorScheme.tertiaryContainer else Color.Transparent
    Surface(color = background, shape = MaterialTheme.shapes.extraSmall) {
        Row(
            modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = (field.depth * 12).dp, top = 2.dp, bottom = 2.dp),
        ) {
            Text(
                text = field.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(FIELD_NAME_WIDTH.dp),
            )
            Text(
                text = field.value,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = if (field.warning) MaterialTheme.colorScheme.error else Color.Unspecified,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private const val FIELD_NAME_WIDTH = 112

/** Offset, hex and ASCII columns, [BYTES_PER_LINE] bytes a line, with [selected]'s bytes on a coloured background. */
internal fun hexDump(bytes: ByteString, selected: PacketField?, highlight: Color): AnnotatedString =
    buildAnnotatedString {
        val range = selected?.offset?.let { it until it + selected.length }
        for (line in 0 until (bytes.size + BYTES_PER_LINE - 1) / BYTES_PER_LINE) {
            val start = line * BYTES_PER_LINE
            append(start.toString(HEX_RADIX).padStart(4, '0'))
            append("  ")
            for (i in start until start + BYTES_PER_LINE) {
                if (i < bytes.size) {
                    val text = (bytes[i].toInt() and 0xFF).toString(HEX_RADIX).padStart(2, '0')
                    if (range != null && i in range) {
                        withStyle(SpanStyle(background = highlight)) { append(text) }
                    } else {
                        append(text)
                    }
                } else {
                    append("  ")
                }
                append(' ')
            }
            append(' ')
            for (i in start until minOf(start + BYTES_PER_LINE, bytes.size)) {
                val c = bytes[i].toInt() and 0xFF
                append(if (c in PRINTABLE) c.toChar() else '.')
            }
            if (start + BYTES_PER_LINE < bytes.size) append('\n')
        }
    }

private val PRINTABLE = 0x20..0x7E

/** Padding for lists in the packet tab. */
internal val PacketListPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
