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

import org.jetbrains.compose.resources.StringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_contacts
import org.meshtastic.core.resources.jencore_discover
import org.meshtastic.core.resources.jencore_identity
import org.meshtastic.core.resources.jencore_neighbors
import org.meshtastic.core.resources.jencore_stats
import org.meshtastic.core.resources.jencore_status

/** Local JenCore commands exposed on the JenCore tab. All run on the connected radio via `/nexus-local`. */
enum class JenCoreCommand(val wire: String, val labelRes: StringResource) {
    STATUS("STATUS", Res.string.jencore_status),
    IDENTITY("IDENTITY", Res.string.jencore_identity),
    STATS("STATS", Res.string.jencore_stats),
    DISCOVER("DISCOVER", Res.string.jencore_discover),
    NEIGHBORS("NEIGHBORS", Res.string.jencore_neighbors),
    CONTACTS("CONTACTS", Res.string.jencore_contacts),
    ;

    fun format(): String = "$PREFIX $wire"
}

/** The trace hash sizes the firmware originates. Three-byte paths are valid on air but not originated. */
val JENCORE_TRACE_HASH_SIZES = listOf(1, 2, 4)

const val JENCORE_COMMAND_PREFIX = "/nexus-local JC"

fun jenCoreTraceCommand(hashSize: Int, pathHashesHex: String): String =
    "$JENCORE_COMMAND_PREFIX TRACE $hashSize $pathHashesHex"

fun jenCorePingCommand(target: String, hashSize: Int): String = "$JENCORE_COMMAND_PREFIX PING $target $hashSize"

/**
 * Lowercase hex for user-typed hashes, or null when the text is not hex. Spaces and colons are accepted as separators;
 * any other character rejects the whole input. Stripping the non-hex characters instead would turn ordinary text into a
 * valid-looking path (`NEIGHBOR 12` contains the hex digits `eb12`) and send it.
 */
fun jenCoreHexOrNull(input: String): String? {
    val compact = input.trim().filterNot { it == ' ' || it == ':' }
    val isHex = compact.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    return compact.lowercase().takeIf { isHex && it.isNotEmpty() && it.length <= JENCORE_MAX_HEX_CHARS }
}

/** A trace path is a whole number of [hashSize]-byte hashes. */
fun jenCoreTracePathOrNull(input: String, hashSize: Int): String? =
    jenCoreHexOrNull(input)?.takeIf { hashSize > 0 && it.length % (hashSize * HEX_CHARS_PER_BYTE) == 0 }

/** A ping target is either `NEIGHBOR <index>` or a whole number of hex bytes. */
fun jenCorePingTargetOrNull(input: String): String? {
    val neighbor = NEIGHBOR_TARGET.matchEntire(input.trim())
    return if (neighbor != null) {
        "NEIGHBOR ${neighbor.groupValues[1].toInt()}"
    } else {
        jenCoreHexOrNull(input)?.takeIf { it.length % HEX_CHARS_PER_BYTE == 0 }
    }
}

/** 64 hash bytes: the longest MeshCore path, and short enough to keep the command inside one text payload. */
const val JENCORE_MAX_HEX_CHARS = 128

private const val HEX_CHARS_PER_BYTE = 2
private val NEIGHBOR_TARGET = Regex("^NEIGHBOR\\s+(\\d{1,3})$", RegexOption.IGNORE_CASE)
private const val PREFIX = JENCORE_COMMAND_PREFIX
