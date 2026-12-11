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
package org.meshtastic.feature.map.component

import org.meshtastic.core.model.NodeKindFilter
import org.meshtastic.feature.map.BaseMapViewModel
import org.meshtastic.feature.map.LastHeardFilter
import org.meshtastic.proto.Config
import kotlin.test.Test
import kotlin.test.assertEquals

class MapFilterResetTest {
    @Test
    fun `reset turns off every narrowing filter and leaves display options alone`() {
        val calls = mutableListOf<String>()
        fun call(name: String): () -> Unit = { calls += name }
        val actions =
            MapFilterActions(
                onToggleOnlyFavorites = call("favourites"),
                onToggleShowWaypoints = call("waypoints"),
                onToggleShowPrecisionCircle = call("circles"),
                onSelectLastHeard = { calls += "lastHeard:${it.name}" },
                onToggleRoleExcluded = { calls += "role" },
                onClearExcludedRoles = call("clearRoles"),
                onToggleOnlyOnline = call("online"),
                onToggleOnlyDirect = call("direct"),
                onToggleOnlySigned = call("signed"),
                onToggleOnlyEncrypted = call("encrypted"),
                onToggleExcludeMqtt = call("mqtt"),
                onToggleShowIgnored = call("ignored"),
                onToggleIncludeUnknown = call("unknown"),
                onSelectNodeKind = { calls += "kind:${it.name}" },
            )
        val state =
            BaseMapViewModel.MapFilterState(
                onlyFavorites = true,
                showWaypoints = false,
                showPrecisionCircle = true,
                lastHeardFilter = LastHeardFilter.OneHour,
                lastHeardTrackFilter = LastHeardFilter.Any,
                excludedRoles = setOf(Config.DeviceConfig.Role.ROUTER),
                onlyDirect = true,
                includeUnknown = false,
                nodeKind = NodeKindFilter.JENCORE,
            )

        resetMapFilters(state, actions)

        assertEquals(
            listOf("favourites", "clearRoles", "direct", "unknown", "kind:ALL", "lastHeard:Any"),
            calls,
        )
    }
}
