/*
 * Copyright (c) 2026 Meshtastic LLC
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

private const val PREFIX = JENCORE_COMMAND_PREFIX
