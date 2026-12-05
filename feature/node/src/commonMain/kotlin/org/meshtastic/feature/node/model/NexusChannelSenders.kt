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

import org.meshtastic.core.model.Message
import org.meshtastic.core.model.Node

/**
 * The nodes that sent a message on the Nexus channel, most recent first: the nodes the Nexus screens offer as targets,
 * instead of the whole mesh. This phone's own messages and [ourNodeNum] are left out.
 */
fun nexusChannelSenders(messages: List<Message>, ourNodeNum: Int?): List<Node> = messages
    .filter { !it.fromLocal && it.node.num != ourNodeNum && it.node.num != 0 }
    .sortedByDescending { it.receivedTime }
    .distinctBy { it.node.num }
    .map { it.node }

/**
 * Up to [limit] of [nodes] whose name, short name or id contains [query], ignoring case; nothing for under 2 letters.
 */
fun searchNodes(nodes: Collection<Node>, query: String, limit: Int = SEARCH_LIMIT): List<Node> {
    val text = query.trim().removePrefix("!")
    if (text.length < SEARCH_MIN_LENGTH) return emptyList()
    return nodes
        .filter { node ->
            node.user.long_name.contains(text, ignoreCase = true) ||
                node.user.short_name.contains(text, ignoreCase = true) ||
                node.displayName.contains(text, ignoreCase = true) ||
                node.user.id.contains(text, ignoreCase = true)
        }
        .sortedByDescending { it.lastHeard }
        .take(limit)
}

private const val SEARCH_LIMIT = 20
private const val SEARCH_MIN_LENGTH = 2
