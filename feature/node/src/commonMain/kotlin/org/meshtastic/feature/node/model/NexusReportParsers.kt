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

/*
 * Readers for the reports the firmware prints. Those are text for people and change between firmware versions, so each
 * reader accepts whole lines of exactly one known shape and ignores every other line. A report none of whose lines
 * match reads as nothing, and the screen then shows only the raw text.
 */

const val HOP_MATRIX_SIZE = 8
private val HOP_ROW = Regex("^S([0-7]): ((?:\\d+ ?)+)$")

/**
 * The rows of a `HOPMATRIX` answer: for each hop start S, how many packets used 0..S hops. A row is kept only when it
 * has exactly S+1 numbers, which is what the firmware prints; anything else (a row damaged by a lost page) is left out
 * rather than guessed at.
 */
fun parseHopMatrix(lines: List<String>): Map<Int, List<Long>> = lines
    .mapNotNull { line ->
        val match = HOP_ROW.matchEntire(line.trim()) ?: return@mapNotNull null
        val start = match.groupValues[1].toInt()
        val counts = match.groupValues[2].trim().split(' ').mapNotNull { it.toLongOrNull() }
        (start to counts).takeIf { counts.size == start + 1 }
    }
    .toMap()

/** One row of a share-of-total report: a name, its share from 0 to 1, and the printed figures behind it. */
data class NexusShare(val label: String, val fraction: Float, val detail: String)

private const val PERCENT = 100f
private val CHIP_STATE = Regex("^(TX|RX|STBY|FS|SLP|BUSY|ERR|UNK) (\\d+\\.\\d)% \\((\\d+)\\)$")
private val CHANNEL_ROW = Regex("^Ch(\\d+)\\((.*)\\): (\\d+) pkts \\((\\d+\\.\\d)%\\) (\\S+) \\((\\d+\\.\\d)%\\)$")
private const val CH_INDEX = 1
private const val CH_NAME = 2
private const val CH_PACKETS = 3
private const val CH_PERCENT = 4
private const val CH_BYTES = 5
private const val CH_BYTE_PERCENT = 6
private val HEAP_USED = Regex("^U:(\\d+)\\((\\d+)%\\) F:(\\d+)$")

/** The time the radio chip spent in each state, from a `LORACHIPSTATS` answer. */
fun parseChipStats(lines: List<String>): List<NexusShare> = lines.mapNotNull { line ->
    CHIP_STATE.matchEntire(line.trim())?.destructured?.let { (state, percent, samples) ->
        NexusShare(state, percent.toFloat() / PERCENT, "$percent% · $samples")
    }
}

/** Each channel's share of the packets heard, from a `CHANNELSTATS` answer. */
fun parseChannelStats(lines: List<String>): List<NexusShare> = lines.mapNotNull { line ->
    CHANNEL_ROW.matchEntire(line.trim())?.groupValues?.let { part ->
        val detail = "${part[CH_PACKETS]} pkts ${part[CH_PERCENT]}% · ${part[CH_BYTES]} ${part[CH_BYTE_PERCENT]}%"
        NexusShare("${part[CH_INDEX]} ${part[CH_NAME]}".trim(), part[CH_PERCENT].toFloat() / PERCENT, detail)
    }
}

/** The used share of the heap, from a `HEAP` answer. */
fun parseHeap(lines: List<String>): List<NexusShare> = lines.mapNotNull { line ->
    HEAP_USED.matchEntire(line.trim())?.destructured?.let { (used, percent, free) ->
        NexusShare("Heap", percent.toFloat() / PERCENT, "$used used · $free free")
    }
}

/** A report's answer in the form the screen draws it. */
sealed interface NexusReportLayout {
    data class Counters(val counters: List<NexusCounter>) : NexusReportLayout

    data class HopMatrix(val rows: Map<Int, List<Long>>) : NexusReportLayout

    data class Shares(val shares: List<NexusShare>) : NexusReportLayout
}

/** Whether this app lays [this] report out at all; the others are shown as text only, by design. */
val NexusReportKind.hasLayout: Boolean
    get() =
        when (this) {
            NexusReportKind.FIREWALL_STATS,
            NexusReportKind.HOP_MATRIX,
            NexusReportKind.CHIP_STATS,
            NexusReportKind.CHANNEL_STATS,
            NexusReportKind.HEAP,
            -> true

            else -> false
        }

/** The laid-out form of [answer] to a [kind] request, or null when none of its lines has a shape this app knows. */
fun nexusReportLayout(kind: NexusReportKind, answer: NexusAssembledAnswer): NexusReportLayout? = when (kind) {
    NexusReportKind.FIREWALL_STATS ->
        parseFirewallStats(answer.lines).takeIf { it.isNotEmpty() }?.let(NexusReportLayout::Counters)

    NexusReportKind.HOP_MATRIX ->
        parseHopMatrix(answer.pagedLines).takeIf { it.isNotEmpty() }?.let(NexusReportLayout::HopMatrix)

    NexusReportKind.CHIP_STATS ->
        parseChipStats(answer.lines).takeIf { it.isNotEmpty() }?.let(NexusReportLayout::Shares)

    NexusReportKind.CHANNEL_STATS ->
        parseChannelStats(answer.lines).takeIf { it.isNotEmpty() }?.let(NexusReportLayout::Shares)

    NexusReportKind.HEAP -> parseHeap(answer.lines).takeIf { it.isNotEmpty() }?.let(NexusReportLayout::Shares)

    else -> null
}
