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
package org.meshtastic.desktop.tray

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.meshtastic.core.model.ConnectionState
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.PacketRepository
import org.meshtastic.core.repository.ServiceRepository
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.desktop_tray_copy_node_id
import org.meshtastic.core.resources.desktop_tray_nodes_online
import org.meshtastic.core.resources.desktop_tray_quit
import org.meshtastic.core.resources.desktop_tray_show
import org.meshtastic.core.resources.desktop_tray_status_connected
import org.meshtastic.core.resources.desktop_tray_status_connecting
import org.meshtastic.core.resources.desktop_tray_status_disconnected
import org.meshtastic.core.resources.desktop_tray_status_sleeping
import org.meshtastic.core.resources.desktop_tray_tooltip
import org.meshtastic.core.resources.desktop_tray_unread
import org.meshtastic.core.resources.desktop_update_download
import org.meshtastic.desktop.UpdateChecker
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.util.Locale

/** Everything the tray renders, kept in one model so the Linux SNI and Compose backends cannot drift. */
internal data class DesktopTrayModel(val tooltip: String, val items: List<TrayMenuItem>)

/** Snapshot of the radio state the tray cares about, collected on the composition. */
private data class TraySnapshot(
    val connection: ConnectionState,
    val nodeLabel: String?,
    val nodeId: String?,
    val batteryLevel: Int?,
    val onlineNodes: Int,
    val totalNodes: Int,
    val unreadCount: Int,
) {
    val isConnected: Boolean
        get() = connection is ConnectionState.Connected
}

/** Builds the tray tooltip and rows from live radio state. */
@Composable
internal fun rememberDesktopTrayModel(
    openUrl: (String) -> Unit,
    updateInfo: UpdateChecker.UpdateInfo?,
    onShow: () -> Unit,
    onQuit: () -> Unit,
): DesktopTrayModel {
    val snapshot = rememberTraySnapshot()
    val connectionLabel = connectionLabel(snapshot.connection)
    val nodesOnlineLabel =
        stringResource(Res.string.desktop_tray_nodes_online, snapshot.onlineNodes, snapshot.totalNodes)
    val unreadLabel = stringResource(Res.string.desktop_tray_unread, snapshot.unreadCount)
    val updateLabel = updateInfo?.let { stringResource(Res.string.desktop_update_download, it.versionName) }
    val showLabel = stringResource(Res.string.desktop_tray_show)
    val quitLabel = stringResource(Res.string.desktop_tray_quit)
    val copyNodeIdLabel = stringResource(Res.string.desktop_tray_copy_node_id)
    val appLabel = stringResource(Res.string.desktop_tray_tooltip)

    val tooltip = buildString {
        append(appLabel).append('\n').append(connectionLabel)
        if (snapshot.isConnected) {
            snapshot.nodeLabel?.let { append(" · ").append(it) }
            snapshot.batteryLevel?.let { append(" · ").append(it).append('%') }
            append('\n').append(nodesOnlineLabel)
            if (snapshot.unreadCount > 0) append(" · ").append(unreadLabel)
        }
    }

    val items = buildList {
        if (updateInfo != null && updateLabel != null) {
            add(TrayMenuItem(updateLabel) { openUrl(updateInfo.releaseUrl) })
        }
        val statusRow =
            if (snapshot.isConnected && snapshot.nodeLabel != null) {
                "$connectionLabel · ${snapshot.nodeLabel}"
            } else {
                connectionLabel
            }
        add(TrayMenuItem(statusRow, enabled = false))
        if (snapshot.isConnected) {
            val details = buildList {
                snapshot.batteryLevel?.let { add("$it%") }
                add(nodesOnlineLabel)
                if (snapshot.unreadCount > 0) add(unreadLabel)
            }
                .joinToString(" · ")
            add(TrayMenuItem(details, enabled = false))
            if (snapshot.nodeId != null) {
                add(
                    TrayMenuItem(copyNodeIdLabel) {
                        runCatching {
                            Toolkit.getDefaultToolkit()
                                .systemClipboard
                                .setContents(StringSelection(snapshot.nodeId), null)
                        }
                    },
                )
            }
        }
        add(TrayMenuItem(showLabel) { onShow() })
        add(TrayMenuItem(quitLabel) { onQuit() })
    }
    return DesktopTrayModel(tooltip = tooltip, items = items)
}

@Composable
private fun rememberTraySnapshot(): TraySnapshot {
    val serviceRepository = koinInject<ServiceRepository>()
    val nodeRepository = koinInject<NodeRepository>()
    val packetRepository = koinInject<PacketRepository>()
    val connection by serviceRepository.connectionState.collectAsState()
    val myNodeInfo by nodeRepository.myNodeInfo.collectAsState()
    val ourNodeInfo by nodeRepository.ourNodeInfo.collectAsState()
    val totalNodes by nodeRepository.totalNodeCount.collectAsState(initial = 0)
    val onlineNodes by nodeRepository.onlineNodeCount.collectAsState(initial = 0)
    val unreadCount by packetRepository.getUnreadCountTotal().collectAsState(initial = 0)

    val nodeLabel =
        ourNodeInfo?.user?.short_name?.takeIf { it.isNotBlank() }
            ?: ourNodeInfo?.user?.long_name?.takeIf { it.isNotBlank() }
            ?: myNodeInfo?.myNodeNum?.let { String.format(Locale.ROOT, "!%08x", it) }
    return TraySnapshot(
        connection = connection,
        nodeLabel = nodeLabel,
        nodeId = ourNodeInfo?.user?.id?.takeIf { it.isNotBlank() },
        batteryLevel = ourNodeInfo?.batteryLevel?.takeIf { it in TRAY_BATTERY_RANGE },
        onlineNodes = onlineNodes,
        totalNodes = totalNodes,
        unreadCount = unreadCount,
    )
}

@Composable
private fun connectionLabel(connection: ConnectionState): String = when (connection) {
    is ConnectionState.Connected -> stringResource(Res.string.desktop_tray_status_connected)
    is ConnectionState.Connecting -> stringResource(Res.string.desktop_tray_status_connecting)
    is ConnectionState.DeviceSleep -> stringResource(Res.string.desktop_tray_status_sleeping)
    is ConnectionState.Disconnected -> stringResource(Res.string.desktop_tray_status_disconnected)
}

/** Firmware reports 0 or 101 for "unknown", so only this range is a real battery reading. */
private val TRAY_BATTERY_RANGE = 1..100
