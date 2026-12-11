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

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.clear
import org.meshtastic.core.resources.jencore_clear_raw
import org.meshtastic.core.resources.jencore_clear_raw_text
import org.meshtastic.core.resources.jencore_filter_decoded
import org.meshtastic.core.resources.jencore_no_packets
import org.meshtastic.core.resources.jencore_packet_search
import org.meshtastic.core.resources.jencore_packets_no_match
import org.meshtastic.core.resources.jencore_packets_shown
import org.meshtastic.core.resources.jencore_source_meshcore
import org.meshtastic.core.resources.jencore_source_rnode
import org.meshtastic.core.resources.jencore_stats
import org.meshtastic.core.resources.jencore_type_count
import org.meshtastic.core.resources.packets_all
import org.meshtastic.core.resources.packets_last_10_min
import org.meshtastic.core.resources.packets_last_day
import org.meshtastic.core.resources.packets_last_hour
import org.meshtastic.core.resources.packets_min_rssi
import org.meshtastic.core.resources.packets_source_meshtastic
import org.meshtastic.core.resources.packets_view_cards
import org.meshtastic.core.resources.packets_view_compact
import org.meshtastic.core.resources.packets_view_table
import org.meshtastic.core.ui.icon.BarChart
import org.meshtastic.core.ui.icon.Close
import org.meshtastic.core.ui.icon.Delete
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Search

/** Keeps the filter across rotation and tab changes as plain strings. */
private val PacketFilterSaver =
    listSaver<PacketFilter, String>(
        save = { filter ->
            listOf(
                filter.text,
                filter.types.joinToString(","),
                filter.sources.joinToString(",") { it.name },
                filter.decodedOnly.toString(),
                filter.protocol.name,
                filter.typeNames.joinToString("\u0000"),
                filter.minRssi?.toString().orEmpty(),
                filter.windowMillis?.toString().orEmpty(),
            )
        },
        restore = { saved ->
            PacketFilter(
                text = saved[0],
                types = saved[1].split(",").mapNotNull(String::toIntOrNull).toSet(),
                sources =
                saved[2].split(",").mapNotNull { name -> PacketSource.entries.find { it.name == name } }.toSet(),
                decodedOnly = saved[3].toBoolean(),
                protocol = PacketProtocol.entries.find { it.name == saved.getOrNull(4) } ?: PacketProtocol.ALL,
                typeNames = saved.getOrNull(5).orEmpty().split("\u0000").filter { it.isNotEmpty() }.toSet(),
                minRssi = saved.getOrNull(6)?.toIntOrNull(),
                windowMillis = saved.getOrNull(7)?.toLongOrNull(),
            )
        },
    )

/** How the packet list is drawn. */
enum class PacketView {
    CARDS,
    COMPACT,
    TABLE,
}

private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item

@Composable
internal fun PacketLogTab(
    rows: List<JenCorePacketRow>,
    contacts: List<RawTunnelContact>,
    now: Long,
    onClear: () -> Unit,
) {
    if (rows.isEmpty()) {
        CenteredNote(stringResource(Res.string.jencore_no_packets))
        return
    }
    var showStats by rememberSaveable { mutableStateOf(false) }
    var view by rememberSaveable { mutableStateOf(PacketView.CARDS) }
    var filter by rememberSaveable(stateSaver = PacketFilterSaver) { mutableStateOf(PacketFilter()) }
    var opened by remember { mutableStateOf<JenCorePacketRow?>(null) }
    val names = remember(contacts) { MeshCoreHashNames.from(contacts) }
    val shown = remember(rows, filter, names, now) { rows.filteredBy(filter, names, now) }
    val inProtocol = remember(rows, filter.protocol) { rows.filter { filter.protocol.includes(it.source) } }
    val typeCounts = remember(inProtocol) { inProtocol.typeLabelCounts() }
    val sources =
        remember(inProtocol) { PacketSource.entries.filter { source -> inProtocol.any { it.source == source } } }
    opened?.let { PacketDetailDialog(row = it, onDismiss = { opened = null }) }

    Column(modifier = Modifier.fillMaxSize()) {
        ProtocolRow(
            protocol = filter.protocol,
            // A protocol change keeps the search but drops type and source picks that belong to the old one.
            onProtocol = {
                filter = filter.copy(protocol = it, types = emptySet(), typeNames = emptySet(), sources = emptySet())
            },
            view = view,
            onView = { view = it },
        )
        PacketSearchField(text = filter.text, onText = { filter = filter.copy(text = it) })
        PacketFilterRow(
            showStats = showStats,
            onToggleStats = { showStats = !showStats },
            filter = filter,
            onFilter = { filter = it },
            sources = sources,
            typeCounts = typeCounts,
        )
        ShownLine(shown = shown.size, total = rows.size, onClear = onClear)
        when {
            shown.isEmpty() -> CenteredNote(stringResource(Res.string.jencore_packets_no_match))

            showStats -> PacketStats(stats = remember(shown, now) { shown.trafficStats(now) }, names = names)

            view == PacketView.TABLE -> PacketTable(rows = shown, names = names, onOpen = { opened = it })

            view == PacketView.COMPACT ->
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(shown, key = { it.key }) { row ->
                        CompactPacketRow(row = row, names = names, onOpen = { opened = row })
                    }
                }

            else ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PacketListPadding,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.key }) { row ->
                        PacketCard(row = row, names = names, onOpen = { opened = row })
                    }
                }
        }
    }
}

/** Protocol switch on the left, list/compact/table on the right. */
@Composable
private fun ProtocolRow(
    protocol: PacketProtocol,
    onProtocol: (PacketProtocol) -> Unit,
    view: PacketView,
    onView: (PacketView) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            PacketProtocol.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = entry == protocol,
                    onClick = { onProtocol(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index, PacketProtocol.entries.size),
                    label = { Text(protocolLabel(entry), maxLines = 1) },
                )
            }
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            PacketView.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = entry == view,
                    onClick = { onView(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index, PacketView.entries.size),
                    label = { Text(viewLabel(entry), maxLines = 1) },
                )
            }
        }
    }
}

@Composable
private fun protocolLabel(protocol: PacketProtocol): String = when (protocol) {
    PacketProtocol.ALL -> stringResource(Res.string.packets_all)
    PacketProtocol.MESHTASTIC -> stringResource(Res.string.packets_source_meshtastic)
    PacketProtocol.MESHCORE -> stringResource(Res.string.jencore_source_meshcore)
    PacketProtocol.RNODE -> stringResource(Res.string.jencore_source_rnode)
}

@Composable
private fun viewLabel(view: PacketView): String = when (view) {
    PacketView.CARDS -> stringResource(Res.string.packets_view_cards)
    PacketView.COMPACT -> stringResource(Res.string.packets_view_compact)
    PacketView.TABLE -> stringResource(Res.string.packets_view_table)
}

@Composable
private fun CenteredNote(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PacketSearchField(text: String, onText: (String) -> Unit) {
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        singleLine = true,
        placeholder = { Text(stringResource(Res.string.jencore_packet_search)) },
        leadingIcon = { Icon(imageVector = MeshtasticIcons.Search, contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onText("") }) {
                    Icon(imageVector = MeshtasticIcons.Close, contentDescription = stringResource(Res.string.clear))
                }
            }
        },
    )
}

@Suppress("LongParameterList")
@Composable
private fun PacketFilterRow(
    showStats: Boolean,
    onToggleStats: () -> Unit,
    filter: PacketFilter,
    onFilter: (PacketFilter) -> Unit,
    sources: List<PacketSource>,
    typeCounts: List<Pair<String, Int>>,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = showStats,
            onClick = onToggleStats,
            label = { Text(stringResource(Res.string.jencore_stats)) },
            leadingIcon = {
                Icon(imageVector = MeshtasticIcons.BarChart, contentDescription = null, modifier = Modifier.size(18.dp))
            },
        )
        FilterChip(
            selected = filter.decodedOnly,
            onClick = { onFilter(filter.copy(decodedOnly = !filter.decodedOnly)) },
            label = { Text(stringResource(Res.string.jencore_filter_decoded)) },
        )
        // With one source there is nothing to choose between.
        if (sources.size > 1) {
            sources.forEach { source ->
                FilterChip(
                    selected = source in filter.sources,
                    onClick = { onFilter(filter.copy(sources = filter.sources.toggled(source))) },
                    label = { Text(sourceLabel(source)) },
                )
            }
        }
        WINDOWS.forEach { window ->
            FilterChip(
                selected = filter.windowMillis == window,
                onClick = { onFilter(filter.copy(windowMillis = window.takeIf { filter.windowMillis != it })) },
                label = { Text(windowLabel(window)) },
            )
        }
        RSSI_FLOORS.forEach { floor ->
            FilterChip(
                selected = filter.minRssi == floor,
                onClick = { onFilter(filter.copy(minRssi = floor.takeIf { filter.minRssi != it })) },
                label = { Text(stringResource(Res.string.packets_min_rssi, floor)) },
            )
        }
        typeCounts.forEach { (type, count) ->
            FilterChip(
                selected = type in filter.typeNames,
                onClick = { onFilter(filter.copy(typeNames = filter.typeNames.toggled(type))) },
                label = { Text(stringResource(Res.string.jencore_type_count, type, count)) },
            )
        }
    }
}

@Composable
private fun ShownLine(shown: Int, total: Int, onClear: () -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(Res.string.jencore_packets_shown, shown, total),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { confirmClear = true }) {
            Icon(
                imageVector = MeshtasticIcons.Delete,
                contentDescription = stringResource(Res.string.jencore_clear_raw),
            )
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(Res.string.jencore_clear_raw)) },
            text = { Text(stringResource(Res.string.jencore_clear_raw_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClear()
                    },
                ) {
                    Text(stringResource(Res.string.clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}

private const val TEN_MINUTES = 10 * 60_000L
private const val ONE_HOUR = 60 * 60_000L
private const val ONE_DAY = 24 * ONE_HOUR
private val WINDOWS = listOf(TEN_MINUTES, ONE_HOUR, ONE_DAY)
private val RSSI_FLOORS = listOf(-100, -80)

@Composable
private fun windowLabel(window: Long): String = when (window) {
    TEN_MINUTES -> stringResource(Res.string.packets_last_10_min)
    ONE_HOUR -> stringResource(Res.string.packets_last_hour)
    else -> stringResource(Res.string.packets_last_day)
}
