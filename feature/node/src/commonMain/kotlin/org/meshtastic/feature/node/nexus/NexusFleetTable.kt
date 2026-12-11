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
package org.meshtastic.feature.node.nexus

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_fleet_col_drops
import org.meshtastic.core.resources.nexus_fleet_col_heap
import org.meshtastic.core.resources.nexus_fleet_col_node
import org.meshtastic.core.resources.nexus_fleet_col_uptime
import org.meshtastic.core.resources.nexus_fleet_col_version
import org.meshtastic.core.resources.nexus_fleet_export
import org.meshtastic.core.ui.util.rememberSaveFileLauncher
import org.meshtastic.feature.node.model.NexusFleetColumn
import org.meshtastic.feature.node.model.NexusFleetLevel
import org.meshtastic.feature.node.model.NexusFleetRow
import org.meshtastic.feature.node.model.dropsLevel
import org.meshtastic.feature.node.model.fleetCsv
import org.meshtastic.feature.node.model.heapLevel
import org.meshtastic.feature.node.model.sortFleet
import org.meshtastic.feature.node.model.versionLevel

private const val PERCENT = 100f
private const val SECONDS_PER_DAY = 86_400L
private const val SECONDS_PER_HOUR = 3_600L

private fun NexusFleetColumn.width(): Dp = when (this) {
    NexusFleetColumn.NODE -> 120.dp
    NexusFleetColumn.VERSION -> 110.dp
    NexusFleetColumn.UPTIME -> 72.dp
    NexusFleetColumn.HEAP -> 56.dp
    NexusFleetColumn.DROPS -> 64.dp
}

@Composable
private fun NexusFleetColumn.title(): String = stringResource(
    when (this) {
        NexusFleetColumn.NODE -> Res.string.nexus_fleet_col_node
        NexusFleetColumn.VERSION -> Res.string.nexus_fleet_col_version
        NexusFleetColumn.UPTIME -> Res.string.nexus_fleet_col_uptime
        NexusFleetColumn.HEAP -> Res.string.nexus_fleet_col_heap
        NexusFleetColumn.DROPS -> Res.string.nexus_fleet_col_drops
    },
)

private fun shortUptime(seconds: Long): String = if (seconds >= SECONDS_PER_DAY) {
    "${seconds / SECONDS_PER_DAY}d ${seconds % SECONDS_PER_DAY / SECONDS_PER_HOUR}h"
} else {
    "${seconds / SECONDS_PER_HOUR}h"
}

/**
 * The fleet as a table: one line per node, tap a header to sort (again to flip). Older firmware, a full heap or many
 * drops are coloured: amber to watch, red when bad, each with a mark so colour is not the only sign.
 */
@Composable
internal fun NexusFleetTable(rows: List<NexusFleetRow>, onSave: (CommonUri, String) -> Unit) {
    var column by rememberSaveable { mutableStateOf(NexusFleetColumn.HEAP) }
    var descending by rememberSaveable { mutableStateOf(true) }
    val sorted = remember(rows, column, descending) { sortFleet(rows, column, descending) }
    val save = rememberSaveFileLauncher { uri -> onSave(uri, fleetCsv(sorted)) }
    Column {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    NexusFleetColumn.entries.forEach { c ->
                        val arrow = if (c == column) (if (descending) " ▼" else " ▲") else ""
                        Cell(
                            text = c.title() + arrow,
                            width = c.width(),
                            bold = true,
                            modifier = Modifier.clickable { if (c == column) descending = !descending else column = c },
                        )
                    }
                }
                sorted.forEach { row ->
                    Row {
                        Cell(row.name, NexusFleetColumn.NODE.width(), bold = true)
                        LevelCell(row.version ?: "–", NexusFleetColumn.VERSION.width(), versionLevel(row.standing))
                        Cell(row.uptimeSeconds?.let(::shortUptime) ?: "–", NexusFleetColumn.UPTIME.width())
                        LevelCell(
                            row.heapPercent?.let { "$it%" } ?: "–",
                            NexusFleetColumn.HEAP.width(),
                            heapLevel(row.heapPercent),
                        )
                        LevelCell(
                            row.dropShare?.let { NumberFormatter.format(it * PERCENT, 1) + "%" } ?: "–",
                            NexusFleetColumn.DROPS.width(),
                            dropsLevel(row.dropShare),
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
        OutlinedButton(
            onClick = { save("fleet-$nowMillis.csv", "text/csv") },
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Text(stringResource(Res.string.nexus_fleet_export))
        }
    }
}

@Composable
private fun LevelCell(text: String, width: Dp, level: NexusFleetLevel) {
    val (background, mark) =
        when (level) {
            NexusFleetLevel.OK -> Color.Transparent to ""
            NexusFleetLevel.WATCH -> MaterialTheme.colorScheme.tertiaryContainer to " !"
            NexusFleetLevel.BAD -> MaterialTheme.colorScheme.errorContainer to " !!"
        }
    Cell(text + mark, width, modifier = Modifier.background(background))
}

@Composable
private fun Cell(text: String, width: Dp, modifier: Modifier = Modifier, bold: Boolean = false) {
    Text(
        text = text,
        modifier = modifier.width(width).padding(horizontal = 4.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = FontFamily.Monospace,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
