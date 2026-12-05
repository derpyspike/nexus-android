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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.meshCoreRouteName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_hash_bytes
import org.meshtastic.core.resources.jencore_heard_direct
import org.meshtastic.core.resources.jencore_hops_left
import org.meshtastic.core.resources.jencore_hops_passed
import org.meshtastic.core.resources.jencore_hops_passed_truncated
import org.meshtastic.core.resources.jencore_one_hop
import org.meshtastic.core.resources.jencore_path_remaining
import org.meshtastic.core.resources.jencore_path_travelled
import org.meshtastic.core.resources.jencore_route_direct
import org.meshtastic.core.resources.jencore_route_flood
import org.meshtastic.core.resources.jencore_route_transport_direct
import org.meshtastic.core.resources.jencore_route_transport_flood

private const val ROUTE_DIRECT = 2
private const val ROUTE_TRANSPORT_DIRECT = 3

@Composable
internal fun routeLabel(routeType: Int): String = when (routeType) {
    ROUTE_TRANSPORT_FLOOD -> stringResource(Res.string.jencore_route_transport_flood)
    ROUTE_FLOOD -> stringResource(Res.string.jencore_route_flood)
    ROUTE_DIRECT -> stringResource(Res.string.jencore_route_direct)
    ROUTE_TRANSPORT_DIRECT -> stringResource(Res.string.jencore_route_transport_direct)
    else -> meshCoreRouteName(routeType)
}

/**
 * How far the packet came. A flood packet's path is the repeaters it already passed, so an empty one means we heard the
 * sender itself; a direct packet's path is what it still has ahead, which says nothing about where it has been.
 */
@Composable
private fun hopsLabel(row: JenCorePacketRow): String? {
    val hops = row.path.size
    return when {
        !row.isFlood -> if (hops > 0) stringResource(Res.string.jencore_hops_left, hops) else null
        row.pathTruncated -> stringResource(Res.string.jencore_hops_passed_truncated, hops)
        hops == 0 -> stringResource(Res.string.jencore_heard_direct)
        hops == 1 -> stringResource(Res.string.jencore_one_hop)
        else -> stringResource(Res.string.jencore_hops_passed, hops)
    }
}

/** Route type, hash size and hop count on one line, then the path itself with the names it resolves to. */
@Composable
internal fun PacketRoute(row: JenCorePacketRow, names: MeshCoreHashNames) {
    val summary =
        listOfNotNull(
            row.routeType?.let { routeLabel(it) },
            row.hashSize?.let { stringResource(Res.string.jencore_hash_bytes, it) },
            hopsLabel(row),
        )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (summary.isNotEmpty()) Text(text = summary.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        if (row.path.isNotEmpty()) {
            Text(
                text =
                stringResource(
                    if (row.isFlood) Res.string.jencore_path_travelled else Res.string.jencore_path_remaining,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PathChips(row = row, names = names)
        }
    }
}
