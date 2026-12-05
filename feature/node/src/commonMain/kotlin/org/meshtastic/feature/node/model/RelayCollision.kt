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

import org.meshtastic.core.model.Node

/** A relay byte that several known nodes share: a packet relayed under it could have come from any of [nodes]. */
data class RelayCollision(val byte: Int, val nodes: List<Node>)

private const val RELAY_BYTE_MASK = 0xFF

/**
 * The relay bytes more than one known node ends in, the most crowded first, each with its nodes most recently heard
 * first. A packet only carries the last byte of the relay's number, so for these bytes a relay guess cannot tell the
 * nodes apart. [ourNodeNum] is left out: this radio never hears itself relay.
 */
fun relayCollisions(nodes: Collection<Node>, ourNodeNum: Int?): List<RelayCollision> = nodes
    .filter { it.num != ourNodeNum }
    .groupBy { it.num and RELAY_BYTE_MASK }
    .filterValues { it.size > 1 }
    .map { (byte, sharing) -> RelayCollision(byte, sharing.sortedByDescending { it.lastHeard }) }
    .sortedWith(compareByDescending<RelayCollision> { it.nodes.size }.thenBy { it.byte })
