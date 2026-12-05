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

import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.RawTunnelContact
import kotlin.math.abs

/** How the contact list is ordered inside each group. */
enum class ContactSort {
    LAST_HEARD,
    NAME,
    SIGNAL,
}

/** What the contacts tab is currently showing. [nodeType] null means every type. */
data class ContactQuery(
    val text: String = "",
    val nodeType: Int? = null,
    val filterByType: Boolean = false,
    val directOnly: Boolean = false,
    val sort: ContactSort = ContactSort.LAST_HEARD,
)

/** Contacts of one MeshCore node type, already filtered and sorted. */
data class ContactGroup(val nodeType: Int?, val contacts: List<RawTunnelContact>)

/** Hops the contact's last advert took to reach us; an advert heard first-hand has an empty path. */
val RawTunnelContact.hops: Int
    get() = pathHashes.size

private val RawTunnelContact.keyHex: String
    get() = publicKey.hex()

/** Infrastructure first, then people, then everything else by type number; unknown last. */
private fun groupRank(nodeType: Int?): Int = when (nodeType) {
    MESHCORE_TYPE_REPEATER -> 0
    MESHCORE_TYPE_ROOM -> 1
    MESHCORE_TYPE_CHAT -> 2
    null -> Int.MAX_VALUE
    else -> nodeType + GROUP_RANK_OFFSET
}

private fun RawTunnelContact.matches(query: ContactQuery): Boolean {
    val needle = query.text.trim()
    val textMatches =
        needle.isEmpty() || name.contains(needle, ignoreCase = true) || keyHex.contains(needle, ignoreCase = true)
    val typeMatches = !query.filterByType || nodeType == query.nodeType
    val directMatches = !query.directOnly || hops == 0
    return textMatches && typeMatches && directMatches
}

private fun comparatorFor(sort: ContactSort): Comparator<RawTunnelContact> = when (sort) {
    ContactSort.LAST_HEARD -> compareByDescending { it.lastHeard }

    ContactSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }

    // Strongest first; a contact with no reading sorts after every contact that has one.
    ContactSort.SIGNAL ->
        compareByDescending<RawTunnelContact> { it.rssi != null }
            .thenByDescending { it.rssi ?: Int.MIN_VALUE }
            .thenByDescending { it.snr ?: Float.NEGATIVE_INFINITY }
}

/** Filters by [query], sorts, and splits the result into one group per node type. */
fun List<RawTunnelContact>.groupedBy(query: ContactQuery): List<ContactGroup> = filter {
    it.matches(query)
}
    .sortedWith(comparatorFor(query.sort).thenBy { it.keyHex })
    .groupBy { it.nodeType }
    .map { (type, contacts) -> ContactGroup(type, contacts) }
    .sortedBy { groupRank(it.nodeType) }

/** Contacts per node type in group order, for the filter chips. */
fun List<RawTunnelContact>.typeCounts(): List<Pair<Int?, Int>> = groupingBy {
    it.nodeType
}
    .eachCount()
    .toList()
    .sortedBy { groupRank(it.first) }

internal const val MESHCORE_TYPE_CHAT = 1
internal const val MESHCORE_TYPE_REPEATER = 2
internal const val MESHCORE_TYPE_ROOM = 3
private const val GROUP_RANK_OFFSET = 10

/** A clock further off than this is flagged: it is wrong, not just late. */
internal const val CLOCK_OFFSET_WARN_SECONDS = 300L

/** True when the contact's clock was more than [CLOCK_OFFSET_WARN_SECONDS] away from ours. */
val RawTunnelContact.clockIsOff: Boolean
    get() = clockOffsetSeconds?.let { abs(it) > CLOCK_OFFSET_WARN_SECONDS } ?: false

/** The hash width as MeshCore clients write it: `1B`, `2B` or `3B`. */
val RawTunnelContact.hashSizeLabel: String?
    get() = hashSize?.let { "${it}B" }

/**
 * A signed offset in its two largest units, e.g. `+3 s`, `-2 min 5 s`, `+4 d 6 h`. Positive means the other clock is
 * ahead of ours.
 */
fun formatClockOffset(seconds: Long): String {
    val sign = if (seconds < 0) "-" else "+"
    var rest = abs(seconds)
    val parts = mutableListOf<String>()
    for ((unitSeconds, label) in OFFSET_UNITS) {
        val amount = rest / unitSeconds
        rest %= unitSeconds
        if (amount > 0 && parts.size < OFFSET_PARTS) parts += "$amount $label"
    }
    return sign + (parts.takeIf { it.isNotEmpty() }?.joinToString(" ") ?: "0 s")
}

private const val OFFSET_PARTS = 2
private val OFFSET_UNITS = listOf(31_536_000L to "y", 86_400L to "d", 3_600L to "h", 60L to "min", 1L to "s")

/** Latitude and longitude with five decimals, about a metre. */
internal fun formatPosition(position: Pair<Double, Double>): String =
    "${NumberFormatter.format(position.first, POSITION_DECIMALS)}, " +
        NumberFormatter.format(position.second, POSITION_DECIMALS)

private const val POSITION_DECIMALS = 5
