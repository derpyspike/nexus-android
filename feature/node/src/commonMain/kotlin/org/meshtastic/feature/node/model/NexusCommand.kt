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
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_command_info
import org.meshtastic.core.resources.nexus_command_rssi
import org.meshtastic.core.resources.nexus_command_rt
import org.meshtastic.core.resources.nexus_command_settings
import org.meshtastic.core.resources.nexus_command_stats
import org.meshtastic.core.resources.nexus_command_telemetry

/** Targeted Nexus firmware commands exposed on the node-detail screen. */
enum class NexusCommand(val token: String, val labelRes: StringResource) {
    RSSI("rssi", Res.string.nexus_command_rssi),
    TELEMETRY("telemetry", Res.string.nexus_command_telemetry),
    RT("rt", Res.string.nexus_command_rt),
    INFO("info", Res.string.nexus_command_info),
    SETTINGS("settings", Res.string.nexus_command_settings),
    STATS("stats", Res.string.nexus_command_stats),
    ;

    /** Builds the broadcast payload that targets [nodeNum] on a Nexus channel. */
    fun format(nodeNum: Int): String = "/nexus-device ${NodeAddress.numToDefaultId(nodeNum)} $token"
}
