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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_hop_matrix_legend
import org.meshtastic.core.resources.nexus_hop_start
import org.meshtastic.core.resources.nexus_report_no_difference
import org.meshtastic.feature.node.model.HOP_MATRIX_SIZE
import org.meshtastic.feature.node.model.NexusCounter
import org.meshtastic.feature.node.model.NexusDiffLine
import org.meshtastic.feature.node.model.NexusShare

/** Counters grouped as the firmware groups them; a rule that dropped nothing is dimmed so the busy ones stand out. */
@Composable
internal fun NexusCounterTable(counters: List<NexusCounter>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        counters
            .groupBy { it.group }
            .forEach { (group, rows) ->
                Text(
                    text = group,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                rows.forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        val color =
                            if (row.value == 0L) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        Text(
                            text = row.label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = color,
                        )
                        Text(
                            text = row.value.toString(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = color,
                        )
                    }
                }
            }
    }
}

private const val MIN_CELL_ALPHA = 0.08f
private const val MAX_CELL_ALPHA = 0.9f

/**
 * The hop matrix as a heat-map: one row per starting hop limit, one column per hops used, darker for more packets. A
 * row that did not arrive whole shows as question marks; cells above the diagonal cannot occur and stay empty.
 */
@Composable
internal fun NexusHopMatrix(rows: Map<Int, List<Long>>, modifier: Modifier = Modifier) {
    val peak = rows.values.flatten().maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Column(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Box(modifier = Modifier.width(HEADER_WIDTH))
            repeat(HOP_MATRIX_SIZE) { used -> HopCell(text = used.toString(), alpha = 0f) }
        }
        repeat(HOP_MATRIX_SIZE) { start ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.nexus_hop_start, start),
                    modifier = Modifier.width(HEADER_WIDTH),
                    style = MaterialTheme.typography.labelSmall,
                )
                val counts = rows[start]
                repeat(HOP_MATRIX_SIZE) { used ->
                    when {
                        used > start -> HopCell(text = "", alpha = 0f)

                        counts == null -> HopCell(text = "?", alpha = 0f)

                        else -> {
                            val count = counts[used]
                            val share = count.toFloat() / peak
                            val alpha =
                                if (count == 0L) 0f else MIN_CELL_ALPHA + share * (MAX_CELL_ALPHA - MIN_CELL_ALPHA)
                            HopCell(text = count.toString(), alpha = alpha)
                        }
                    }
                }
            }
        }
        Text(
            text = stringResource(Res.string.nexus_hop_matrix_legend),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val HEADER_WIDTH = 52.dp
private val CELL_WIDTH = 46.dp
private val CELL_HEIGHT = 28.dp
private const val DARK_CELL_ALPHA = 0.5f

@Composable
private fun HopCell(text: String, alpha: Float) {
    Box(
        modifier =
        Modifier.size(width = CELL_WIDTH, height = CELL_HEIGHT)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = alpha)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            color =
            if (alpha > DARK_CELL_ALPHA) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

/** Shares of a total as bars, each with the figures the firmware printed for it. */
@Composable
internal fun NexusShareBars(shares: List<NexusShare>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        shares.forEach { share ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = share.label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = share.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LinearProgressIndicator(
                    progress = { share.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Only the lines that differ between two texts: removed ones in red with `-`, added ones with `+`. */
@Composable
internal fun NexusDiffView(diff: List<NexusDiffLine>, modifier: Modifier = Modifier) {
    val changed = diff.filter { it.kind != NexusDiffLine.Kind.SAME }
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (changed.isEmpty()) {
            Text(
                text = stringResource(Res.string.nexus_report_no_difference),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        changed.forEach { line ->
            val removed = line.kind == NexusDiffLine.Kind.REMOVED
            Text(
                text = "${if (removed) "-" else "+"} ${line.text}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = if (removed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
    }
}
