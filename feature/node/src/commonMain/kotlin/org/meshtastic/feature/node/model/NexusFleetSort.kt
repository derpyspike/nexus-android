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
package org.meshtastic.feature.node.model

/** The columns of the fleet table. */
enum class NexusFleetColumn {
    NODE,
    VERSION,
    UPTIME,
    HEAP,
    DROPS,
}

/** [rows] sorted by [column]; nodes with no value for it go last either way. */
fun sortFleet(rows: List<NexusFleetRow>, column: NexusFleetColumn, descending: Boolean): List<NexusFleetRow> {
    val known: (NexusFleetRow) -> Boolean = {
        when (column) {
            NexusFleetColumn.NODE -> true
            NexusFleetColumn.VERSION -> it.version != null
            NexusFleetColumn.UPTIME -> it.uptimeSeconds != null
            NexusFleetColumn.HEAP -> it.heapPercent != null
            NexusFleetColumn.DROPS -> it.dropShare != null
        }
    }
    val comparator: Comparator<NexusFleetRow> =
        when (column) {
            NexusFleetColumn.NODE -> compareBy { it.name.lowercase() }
            NexusFleetColumn.VERSION -> compareBy { it.version }
            NexusFleetColumn.UPTIME -> compareBy { it.uptimeSeconds }
            NexusFleetColumn.HEAP -> compareBy { it.heapPercent }
            NexusFleetColumn.DROPS -> compareBy { it.dropShare }
        }
    val (withValue, without) = rows.partition(known)
    val sorted = withValue.sortedWith(if (descending) comparator.reversed() else comparator)
    return sorted + without
}

/** How worrying a value is, for the cell colour. */
enum class NexusFleetLevel {
    OK,
    WATCH,
    BAD,
}

private const val HEAP_WATCH = 70
private const val HEAP_BAD = 85
private const val DROPS_WATCH = 0.05f
private const val DROPS_BAD = 0.10f

fun heapLevel(percent: Int?): NexusFleetLevel = when {
    percent == null -> NexusFleetLevel.OK
    percent >= HEAP_BAD -> NexusFleetLevel.BAD
    percent >= HEAP_WATCH -> NexusFleetLevel.WATCH
    else -> NexusFleetLevel.OK
}

fun dropsLevel(share: Float?): NexusFleetLevel = when {
    share == null -> NexusFleetLevel.OK
    share >= DROPS_BAD -> NexusFleetLevel.BAD
    share >= DROPS_WATCH -> NexusFleetLevel.WATCH
    else -> NexusFleetLevel.OK
}

fun versionLevel(standing: NexusVersionStanding?): NexusFleetLevel = when (standing) {
    NexusVersionStanding.OLDER -> NexusFleetLevel.BAD
    NexusVersionStanding.DIFFERENT -> NexusFleetLevel.WATCH
    else -> NexusFleetLevel.OK
}

/** The table as CSV, one node a line; empty cells for values never asked. Names with commas or quotes are quoted. */
fun fleetCsv(rows: List<NexusFleetRow>): String = buildString {
    appendLine("node_num,name,version,uptime_s,heap_pct,processed,dropped,last_answer_ms")
    rows.forEach { row ->
        val name =
            row.name.let {
                if (it.any { c -> c == ',' || c == '"' || c == '\n' }) "\"" + it.replace("\"", "\"\"") + "\"" else it
            }
        appendLine(
            listOf(
                row.nodeNum.toUInt().toString(),
                name,
                row.version.orEmpty(),
                row.uptimeSeconds?.toString().orEmpty(),
                row.heapPercent?.toString().orEmpty(),
                row.processed?.toString().orEmpty(),
                row.dropped?.toString().orEmpty(),
                row.lastAnswer.toString(),
            )
                .joinToString(","),
        )
    }
}
