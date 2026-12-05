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
package org.meshtastic.core.model

/** What a MeshCore path or sender hash matched among the known public keys. */
data class MeshCoreHashMatch(
    /** The name when exactly one known key starts with the hash; null when none or several do. */
    val name: String?,
    /** How many known keys start with the hash. A 1-byte hash often fits more than one. */
    val count: Int,
)

/**
 * Turns MeshCore path hashes (the first 1-4 bytes of a public key) back into names, from keys the app has seen in full:
 * the MeshCore contacts heard through the raw tunnel, and nodes of the node list marked JenCore that carry a key.
 *
 * A hash only gets a name when exactly one known key fits it, because a short prefix can belong to several nodes.
 */
class MeshCoreHashNames(keys: List<Pair<String, String>>) {
    private val keys = keys.map { (key, name) -> key.lowercase() to name }.distinctBy { it.first }
    private val cache = mutableMapOf<String, MeshCoreHashMatch>()

    fun match(hashHex: String): MeshCoreHashMatch = cache.getOrPut(hashHex.lowercase()) {
        val needle = hashHex.lowercase()
        val found = if (needle.isEmpty()) emptyList() else keys.filter { (key, _) -> key.startsWith(needle) }
        MeshCoreHashMatch(name = found.singleOrNull()?.second, count = found.size)
    }

    fun nameOf(hashHex: String): String? = match(hashHex).name

    /** The hash followed by its name when one is known, e.g. `a1b2 Hill`; the hex alone otherwise. */
    fun label(hashHex: String): String = nameOf(hashHex)?.let { "$hashHex $it" } ?: hashHex

    companion object {
        val EMPTY = MeshCoreHashNames(emptyList())

        private const val MIN_KEY_BYTES = 4

        /** Advert contacts first, so their names win over a node-list entry with the same key. */
        fun from(contacts: List<RawTunnelContact>, nodes: List<Node> = emptyList()): MeshCoreHashNames =
            MeshCoreHashNames(
                contacts.map { it.publicKey.hex() to it.name } +
                    nodes
                        .filter { it.isJenCore }
                        .mapNotNull { node ->
                            (node.publicKey ?: node.user.public_key)
                                .takeIf { it.size >= MIN_KEY_BYTES }
                                ?.let { key -> key.hex() to node.user.long_name.ifBlank { node.user.short_name } }
                                ?.takeIf { it.second.isNotBlank() }
                        },
            )
    }
}
