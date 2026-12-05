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

import org.meshtastic.core.model.Node
import org.meshtastic.core.model.RawTunnelContact

/** Someone a trace or ping can be aimed at: a name and the public key its path hash is cut from. */
data class TraceContact(
    val name: String,
    val keyHex: String,
    /** MeshCore node type from the advert; null for a node from the Meshtastic node list. */
    val nodeType: Int? = null,
    /** Epoch millis; null when never heard. */
    val lastHeard: Long? = null,
    /** Repeaters the last advert passed; null when unknown. */
    val hops: Int? = null,
) {
    /** The first [size] bytes of the key in hex, which is what MeshCore uses as a path hash. */
    fun hashPrefix(size: Int): String = keyHex.take(size * HEX_PER_BYTE)
}

/**
 * Everyone a trace or ping can target: the MeshCore contacts heard through the raw tunnel, newest first, then the nodes
 * of the Meshtastic node list that are marked JenCore and have a key, by name. A key in both lists appears once.
 *
 * The raw contacts are the reliable source: a converted JenCore node usually arrives without its public key.
 */
fun traceContacts(rawContacts: List<RawTunnelContact>, nodes: List<Node>): List<TraceContact> {
    val fromAdverts =
        rawContacts
            .sortedByDescending { it.lastHeard }
            .map { contact ->
                TraceContact(
                    name = contact.name,
                    keyHex = contact.publicKey.hex(),
                    nodeType = contact.nodeType,
                    lastHeard = contact.lastHeard,
                    hops = contact.pathHashes.size,
                )
            }
    val known = fromAdverts.mapTo(mutableSetOf()) { it.keyHex }
    val fromNodes =
        nodes
            .filter { it.isJenCore }
            .mapNotNull { node ->
                val key = (node.publicKey ?: node.user.public_key).takeIf { it.size >= MIN_KEY_BYTES }?.hex()
                key?.takeIf { known.add(it) }
                    ?.let {
                        TraceContact(
                            name = node.user.long_name.ifBlank { node.user.short_name.ifBlank { node.user.id } },
                            keyHex = it,
                            lastHeard =
                            node.lastHeard.takeIf { heard -> heard > 0 }?.let { s -> s * MILLIS_PER_SECOND },
                        )
                    }
            }
            .sortedBy { it.name.lowercase() }
    return fromAdverts + fromNodes
}

/** Contacts whose name or key contains [text], ignoring case; all of them for a blank text. */
fun List<TraceContact>.matching(text: String): List<TraceContact> {
    val needle = text.trim()
    if (needle.isEmpty()) return this
    return filter { it.name.contains(needle, ignoreCase = true) || it.keyHex.contains(needle, ignoreCase = true) }
}

private const val HEX_PER_BYTE = 2
private const val MIN_KEY_BYTES = 4
private const val MILLIS_PER_SECOND = 1000L
