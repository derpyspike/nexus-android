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

import org.meshtastic.core.model.NodeAddress

/*
 * The three lists of nodes a Nexus node keeps: its favourites, the nodes it ignores the stock way, and Nexus's own
 * ignore list. The first two come back as one long run of `!id:name ` entries that pages cut anywhere; the third as
 * one line per node.
 */

/** Which list of nodes. [query] asks for it; [addVerb] and [removeVerb] change it, each followed by a node id. */
enum class NexusNodeListKind(val query: NexusQuery, val addVerb: String, val removeVerb: String) {
    FAVOURITES(NexusQuery.FAVOURITES, "FAV", "UNFAV"),
    IGNORED(NexusQuery.IGNORED, "IGNORE", "UNIGNORE"),
    NEXUS_IGNORE(NexusQuery.NEXUS_IGNORE, "NIGN ADD", "NIGN REM"),
}

/** A node in one of the lists. [name] is the short name the answering node printed, possibly cut short. */
data class NexusNodeEntry(val num: Int, val name: String)

/**
 * One node's answer read as a list. [started] is false when the first page never arrived, so an empty [entries] then
 * means "nothing was read", not "the list is empty". [complete] is false when pages are missing or the answer announced
 * a different number of nodes than it held.
 */
data class NexusNodeList(val entries: List<NexusNodeEntry>, val started: Boolean, val complete: Boolean)

/** The most nodes Nexus's own ignore list holds. */
const val NEXUS_IGNORE_SLOTS = 64

private const val HEX = 16
private const val SHORT_NAME_MAX = 4
private const val NODE_ID_DIGITS = 8
private val RUN_ENTRY = Regex("!([0-9a-f]{8}):")
private val IGNORE_LINE = Regex("^\\[(\\d+)\\] !([0-9a-f]{8}) \\((.*)\\)$")
private val IGNORE_ANNOUNCED = Regex("^JT: Paging ignore list \\((\\d+) nodes\\)\\.\\.\\.$")
private const val IGNORE_EMPTY = "List empty."
private const val IGNORE_ID = 2
private const val IGNORE_NAME = 3

private val NexusNodeListKind.title: String
    get() =
        when (this) {
            NexusNodeListKind.FAVOURITES -> "JT Favorites:"

            NexusNodeListKind.IGNORED -> "JT Ignored:"

            // The firmware's own title already starts with JT, and the pager adds another.
            NexusNodeListKind.NEXUS_IGNORE -> "JT JT Ignores:"
        }

private fun nodeNum(hex: String): Int? = hex.toUIntOrNull(HEX)?.toInt()?.takeIf { it != 0 }

/**
 * The `!id:name ` entries in [text], a stretch of pages that arrived without a gap. An id counts only when all eight
 * digits and the colon after it are there, so an entry cut by the end of the stretch is left out rather than read
 * short. The name is whatever stands before the next entry; it is for show only and may be cut.
 */
internal fun parseNodeRun(text: String): List<NexusNodeEntry> {
    val matches = RUN_ENTRY.findAll(text).toList()
    return matches.mapIndexedNotNull { index, match ->
        val end = matches.getOrNull(index + 1)?.range?.first ?: text.length
        // Up to the next entry; after the last one, up to where a cut-off next entry would begin.
        val name = text.substring(match.range.last + 1, end).substringBefore('\n').substringBefore(" !").trim()
        nodeNum(match.groupValues[1])?.let {
            NexusNodeEntry(it, name.takeIf { n -> n.length <= SHORT_NAME_MAX }.orEmpty())
        }
    }
}

/** [answer] to a request for the [kind] list. */
fun parseNodeList(kind: NexusNodeListKind, answer: NexusAssembledAnswer): NexusNodeList {
    val started = kind.title in answer.pagedLines
    val whole = answer.missingPages.isEmpty()
    if (kind != NexusNodeListKind.NEXUS_IGNORE) {
        // Each text part is a stretch without a gap; the short acknowledgement among them holds no entries.
        val runs = answer.parts.filterIsInstance<NexusTextPart.Text>()
        val entries = runs.flatMap { parseNodeRun(it.text) }.distinctBy { it.num }
        return NexusNodeList(entries, started, complete = started && whole)
    }
    val entries =
        answer.pagedLines
            .mapNotNull { line ->
                IGNORE_LINE.matchEntire(line.trim())?.let { match ->
                    nodeNum(match.groupValues[IGNORE_ID])?.let {
                        NexusNodeEntry(it, match.groupValues[IGNORE_NAME].takeIf { n -> n != "???" }.orEmpty())
                    }
                }
            }
            .distinctBy { it.num }
    val announced =
        answer.lines.firstNotNullOfOrNull {
            IGNORE_ANNOUNCED.matchEntire(it.trim())?.groupValues?.get(1)?.toIntOrNull()
        }
    val saidEmpty = IGNORE_EMPTY in answer.pagedLines
    val consistent = if (announced != null) announced == entries.size else saidEmpty || entries.isNotEmpty()
    return NexusNodeList(entries, started, complete = started && whole && consistent)
}

/** `FAV !0a1b2c3d`, `NIGN REM !0a1b2c3d` and the like; null for the broadcast address and for 0. */
fun nodeListCommand(kind: NexusNodeListKind, add: Boolean, num: Int?): String? {
    val target = num?.takeIf { it != 0 && it != NodeAddress.NODENUM_BROADCAST } ?: return null
    return "${if (add) kind.addVerb else kind.removeVerb} ${NodeAddress.numToDefaultId(target)}"
}

/** A node id typed as `!0a1b2c3d` or as eight hex digits, or null. */
fun parseNodeId(input: String): Int? {
    val text = input.trim().removePrefix("!")
    return text.takeIf { it.length == NODE_ID_DIGITS }?.let(::nodeNum)
}
