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
 * Readers and command builders for the lists a Nexus node keeps: private-channel allow and block lists, the zero-hop
 * relay list and the group names. Each reader takes one whole line of exactly the shape the firmware prints.
 */

/** The most entries either private-channel list holds. */
const val CHANNEL_LIST_SLOTS = 16

/** The lowest channel hash the firmware accepts in a private-channel list. */
const val CHANNEL_LIST_MIN = 8

/** The highest channel hash there is: it is one byte on the air. */
const val CHANNEL_LIST_MAX = 255

/** How many group names a node holds. */
const val GROUP_SLOTS = 4

private const val RELAY_BYTE_MAX = 0xFF
private const val HEX = 16
private val CHANNEL_LIST_LINE = Regex("^JT (Whitelist|Blacklist):((?: \\d+\\(0x[0-9A-Fa-f]+\\))*)$")
private val CHANNEL_ENTRY = Regex("(\\d+)\\(0x([0-9A-Fa-f]+)\\)")
private val ZERO_HOP_LINE = Regex("^JT ZH \\[([A-Za-z_]+)\\] \\((\\d+)\\): ([0-9A-Fa-f]{2}(?: [0-9A-Fa-f]{2})*)$")
private val ZERO_HOP_EMPTY = Regex("^JT: ZH \\[([A-Za-z_]+)\\] \\(short\\) empty$")
private val GROUPS_LINE =
    Regex("^JT Groups: \\[([^\\[\\]]*)\\] \\[([^\\[\\]]*)\\] \\[([^\\[\\]]*)\\] \\[([^\\[\\]]*)\\]$")
private const val ZH_LABEL = 1
private const val ZH_COUNT = 2
private const val ZH_BYTES = 3

/**
 * The channel hashes of a `PRALLOW LIST` or `PRBLOCK LIST` answer, or null when no line has the shape. [allow] picks
 * which of the two lists the line must name. An entry whose decimal and hex figures disagree spoils the whole line.
 */
fun parseChannelList(lines: List<String>, allow: Boolean): List<Int>? = lines.firstNotNullOfOrNull { line ->
    val match = CHANNEL_LIST_LINE.matchEntire(line.trim()) ?: return@firstNotNullOfOrNull null
    if ((match.groupValues[1] == "Whitelist") != allow) return@firstNotNullOfOrNull null
    val entries =
        CHANNEL_ENTRY.findAll(match.groupValues[2])
            .map { entry ->
                val decimal = entry.groupValues[1].toLongOrNull()
                val hex = entry.groupValues[2].toLongOrNull(HEX)
                decimal?.takeIf { it == hex && it <= Int.MAX_VALUE }?.toInt()
            }
            .toList()
    entries.filterNotNull().takeIf { it.size == entries.size }
}

/** `PRALLOW ADD 123` and friends, or null when [hash] is outside what the firmware takes. */
fun channelListCommand(allow: Boolean, add: Boolean, hash: Int?): String? {
    val value = hash?.takeIf { it in CHANNEL_LIST_MIN..CHANNEL_LIST_MAX } ?: return null
    return "${if (allow) "PRALLOW" else "PRBLOCK"} ${if (add) "ADD" else "REM"} $value"
}

/** A channel hash typed as decimal or as `0x..` hex, or null. */
fun parseChannelHash(input: String): Int? {
    val text = input.trim()
    val value = if (text.startsWith("0x", ignoreCase = true)) text.drop(2).toIntOrNull(HEX) else text.toIntOrNull()
    return value?.takeIf { it in CHANNEL_LIST_MIN..CHANNEL_LIST_MAX }
}

/** The manual zero-hop list of one node: relay bytes, and whether the answer held as many as it announced. */
data class NexusZeroHopList(val label: String, val relays: List<Int>, val complete: Boolean)

/**
 * The relay bytes of a `ZH SHORT` answer, or null when no line has the shape. The firmware announces how many bytes
 * follow; when the count and the bytes disagree the line was cut and the list is marked incomplete, not trusted.
 */
fun parseZeroHopList(lines: List<String>): NexusZeroHopList? = lines.firstNotNullOfOrNull { line ->
    val text = line.trim()
    ZERO_HOP_EMPTY.matchEntire(text)?.let { NexusZeroHopList(it.groupValues[1], emptyList(), complete = true) }
        ?: ZERO_HOP_LINE.matchEntire(text)?.groupValues?.let { part ->
            val relays = part[ZH_BYTES].split(' ').mapNotNull { it.toIntOrNull(HEX) }
            NexusZeroHopList(part[ZH_LABEL], relays, complete = part[ZH_COUNT].toIntOrNull() == relays.size)
        }
}

/** `ZH ADD 3F` or `ZH DEL 3F`, or null when [relay] is not one byte. */
fun zeroHopCommand(add: Boolean, relay: Int?): String? {
    val value = relay?.takeIf { it in 0..RELAY_BYTE_MAX } ?: return null
    return "ZH ${if (add) "ADD" else "DEL"} ${value.toString(HEX).uppercase().padStart(2, '0')}"
}

/** A relay byte typed as one or two hex digits, with or without `0x`, or null. */
fun parseRelayByte(input: String): Int? {
    val text = input.trim().removePrefix("0x").removePrefix("0X")
    return text.takeIf { it.length in 1..2 }?.toIntOrNull(HEX)
}

/** The group names of a `GROUP LIST` answer in slot order, empty slots left out; null when no line has the shape. */
fun parseGroups(lines: List<String>): List<String>? = lines.firstNotNullOfOrNull { line ->
    GROUPS_LINE.matchEntire(line.trim())?.groupValues?.drop(1)?.map { it.trim() }?.filter { it.isNotEmpty() }
}

/** `GROUP ADD name` or `GROUP REM name`, or null when the name is not one the firmware can store. */
fun groupCommand(add: Boolean, name: String): String? =
    nexusGroupNameOrNull(name)?.let { "GROUP ${if (add) "ADD" else "REM"} $it" }

/** A group and the nodes that reported being in it. */
data class NexusGroupMembers(val group: String, val members: List<String>)

/** Who is in which group, from every node's newest `GROUP LIST` answer; group names are compared without case. */
fun nexusGroupMembers(answers: List<NexusQueryAnswer>): List<NexusGroupMembers> = answers
    .newestPerSender()
    .flatMap { item -> parseGroups(item.answer.lines).orEmpty().map { it to item.answer.senderName } }
    .groupBy({ it.first.lowercase() }, { it })
    .map { (_, pairs) -> NexusGroupMembers(pairs.first().first, pairs.map { it.second }.distinct()) }
    .sortedBy { it.group.lowercase() }
