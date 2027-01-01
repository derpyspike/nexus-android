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
package org.meshtastic.desktop.status

import co.touchlab.kermit.Logger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.koin.core.annotation.Single
import org.meshtastic.core.common.util.ioDispatcher
import org.meshtastic.core.common.util.safeCatching
import org.meshtastic.core.database.desktopDataDir
import org.meshtastic.core.model.ConnectionState
import org.meshtastic.core.model.ContactKey
import org.meshtastic.core.model.readableMessageText
import org.meshtastic.core.model.util.getChannel
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.PacketRepository
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.ServiceRepository
import org.meshtastic.desktop.DesktopBuildConfig
import org.meshtastic.proto.User
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Publishes a machine-readable snapshot of the running client for shell integration.
 *
 * A bar widget cannot ask a Compose Desktop process for state directly, and an always-on daemon is out of scope, so the
 * app writes a small JSON file whenever something changes and refreshes it every [HEARTBEAT_MS]. Consumers
 * (`jentastic-ctl`, the Noctalia widget, the Waybar module) read the file and treat anything older than a few
 * heartbeats, or written by a dead pid, as disconnected/stale. The file is removed on a clean shutdown.
 *
 * Location: `$XDG_RUNTIME_DIR/jentastic/status.json`, falling back to `~/.meshtastic/run/status.json` when the session
 * does not define a runtime directory. It is intentionally not written under the data directory on Linux, so it
 * disappears with the session and never looks live after a logout.
 *
 * `channels` carries the most recent text message per configured channel, so the Noctalia panel can show a small
 * conversation overview without opening the app. It is rebuilt on the heartbeat rather than from a packet flow, so a
 * busy mesh cannot turn into a database query per packet.
 */
@Single
class DesktopStatusExporter(
    private val serviceRepository: ServiceRepository,
    private val nodeRepository: NodeRepository,
    private val packetRepository: PacketRepository,
    private val radioConfigRepository: RadioConfigRepository,
) {

    private data class Snapshot(
        val connection: ConnectionState = ConnectionState.Disconnected,
        val nodeNum: Int? = null,
        val nodeId: String? = null,
        val longName: String? = null,
        val shortName: String? = null,
        val hardwareModel: String? = null,
        val firmwareVersion: String? = null,
        val batteryLevel: Int? = null,
        val voltage: Float? = null,
        val totalNodes: Int = 0,
        val onlineNodes: Int = 0,
        val unread: Int = 0,
        val channels: List<ChannelPreview> = emptyList(),
    ) {
        val isConnected: Boolean
            get() = connection is ConnectionState.Connected

        val connectionName: String
            get() =
                when (connection) {
                    is ConnectionState.Connected -> "connected"
                    is ConnectionState.Connecting -> "connecting"
                    is ConnectionState.DeviceSleep -> "sleeping"
                    is ConnectionState.Disconnected -> "disconnected"
                }
    }

    private data class ChannelPreview(
        val index: Int,
        val name: String,
        val text: String,
        val sender: String,
        val time: String,
        val timestamp: Long,
        val unread: Int,
        val fromLocal: Boolean,
        val snr: Float?,
        val rssi: Int?,
        val viaMqtt: Boolean,
        val hopsAway: Int,
    )

    /**
     * Collects state and keeps [statusFile] fresh until this coroutine is cancelled. Call from a scope tied to the
     * application's lifetime; the file is deleted when the scope is cancelled.
     */
    suspend fun run() = coroutineScope {
        Logger.i { "Status bridge writing to ${statusFile().absolutePath}" }
        val latest = MutableStateFlow(Snapshot())
        val nodeCounts =
            combine(nodeRepository.totalNodeCount, nodeRepository.onlineNodeCount) { total, online ->
                total to online
            }
        launch {
            combine(
                serviceRepository.connectionState,
                nodeRepository.myNodeInfo,
                nodeRepository.ourNodeInfo,
                nodeCounts,
                packetRepository.getUnreadCountTotal(),
            ) { connection, myNode, ourNode, counts, unread ->
                Snapshot(
                    connection = connection,
                    nodeNum = myNode?.myNodeNum ?: ourNode?.num?.takeIf { it != 0 },
                    nodeId =
                    ourNode?.user?.id?.takeIf { it.isNotBlank() } ?: myNode?.myNodeNum?.let(::formatNodeId),
                    longName = ourNode?.user?.long_name?.takeIf { it.isNotBlank() },
                    shortName = ourNode?.user?.short_name?.takeIf { it.isNotBlank() },
                    hardwareModel = myNode?.model?.takeIf { it.isNotBlank() },
                    firmwareVersion = myNode?.firmwareVersion?.takeIf { it.isNotBlank() },
                    batteryLevel = ourNode?.batteryLevel?.takeIf { it in BATTERY_RANGE },
                    voltage = ourNode?.voltage?.takeIf { it > 0f },
                    totalNodes = counts.first,
                    onlineNodes = counts.second,
                    unread = unread,
                )
            }
                .collect { latest.value = it }
        }
        try {
            while (isActive) {
                // Channel previews come from the database; keep them off the UI thread and out of the packet path.
                withContext(ioDispatcher) {
                    writeSnapshot(latest.value.copy(channels = buildChannels()))
                }
                delay(HEARTBEAT_MS)
            }
        } finally {
            statusFile().delete()
            File(statusFile().parentFile, "${statusFile().name}.tmp").delete()
            Logger.i { "Status bridge stopped" }
        }
    }

    /** Most recent text message and unread count for each configured channel, newest first. */
    private suspend fun buildChannels(): List<ChannelPreview> {
        val previews =
            withTimeoutOrNull(CHANNEL_QUERY_TIMEOUT_MS) {
                safeCatching {
                    val channelSet = radioConfigRepository.channelSetFlow.first()
                    channelSet.settings.indices
                        .mapNotNull { index ->
                            val contactKey = ContactKey.broadcast(index).value
                            val message =
                                packetRepository
                                    .getMessagesFrom(
                                        contact = contactKey,
                                        limit = 1,
                                        getNode = { userId -> nodeRepository.getNode(userId.orEmpty()) },
                                    )
                                    .first()
                                    .firstOrNull() ?: return@mapNotNull null
                            val channel = channelSet.getChannel(index) ?: return@mapNotNull null
                            ChannelPreview(
                                index = index,
                                name = channel.name,
                                text = readableMessageText(message.text).take(MAX_PREVIEW_CHARS),
                                sender = senderName(message.fromLocal, message.node.user),
                                time = formatMessageTime(message.displayTime),
                                timestamp = message.displayTime,
                                unread = packetRepository.getUnreadCount(contactKey),
                                fromLocal = message.fromLocal,
                                snr = message.snr,
                                rssi = message.rssi,
                                viaMqtt = message.viaMqtt,
                                hopsAway = message.hopsAway,
                            )
                        }
                        .sortedByDescending { it.timestamp }
                        .take(MAX_CHANNELS)
                }
                    .getOrElse { error ->
                        Logger.w(error) { "Could not read channel previews for the status bridge" }
                        emptyList()
                    }
            }
                .orEmpty()
        return previews
    }

    private fun senderName(fromLocal: Boolean, user: User): String = when {
        fromLocal -> "You"
        user.short_name.isNotBlank() -> user.short_name
        user.long_name.isNotBlank() -> user.long_name
        else -> user.id.ifBlank { "unknown" }
    }

    private fun writeSnapshot(snapshot: Snapshot) {
        val target = statusFile()
        val temp = File(target.parentFile, "${target.name}.tmp")
        try {
            target.parentFile?.mkdirs()
            temp.writeText(render(snapshot))
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: IOException) {
            Logger.w(e) { "Could not write the bar status file at ${target.absolutePath}" }
        }
    }

    private fun render(snapshot: Snapshot): String = buildJsonObject {
        put("schema", SCHEMA_VERSION)
        put("app", "Jentastic Desktop")
        put("version", DesktopBuildConfig.VERSION_NAME)
        put("pid", ProcessHandle.current().pid())
        put("updatedAt", System.currentTimeMillis())
        put("connected", snapshot.isConnected)
        put("connectionState", snapshot.connectionName)
        put(
            "node",
            if (snapshot.nodeNum == null && snapshot.nodeId == null) {
                JsonNull
            } else {
                buildJsonObject {
                    put("num", snapshot.nodeNum)
                    put("id", snapshot.nodeId)
                    put("longName", snapshot.longName)
                    put("shortName", snapshot.shortName)
                    put("hardwareModel", snapshot.hardwareModel)
                    put("firmwareVersion", snapshot.firmwareVersion)
                    put("batteryLevel", snapshot.batteryLevel)
                    put("voltage", snapshot.voltage)
                }
            },
        )
        put(
            "nodes",
            buildJsonObject {
                put("total", snapshot.totalNodes)
                put("online", snapshot.onlineNodes)
            },
        )
        put("unread", snapshot.unread)
        put(
            "channels",
            buildJsonArray {
                snapshot.channels.forEach { channel ->
                    add(
                        buildJsonObject {
                            put("index", channel.index)
                            put("name", channel.name)
                            put("text", channel.text)
                            put("sender", channel.sender)
                            put("time", channel.time)
                            put("timestamp", channel.timestamp)
                            put("unread", channel.unread)
                            put("fromLocal", channel.fromLocal)
                            put("snr", channel.snr)
                            put("rssi", channel.rssi)
                            put("viaMqtt", channel.viaMqtt)
                            put("hopsAway", channel.hopsAway)
                        },
                    )
                }
            },
        )
    }
        .toString()

    /** Node id in the Meshtastic `!a1b2c3d4` form; `%08x` prints negative ints as their unsigned value. */
    private fun formatNodeId(nodeNum: Int): String = "!" + String.format(Locale.ROOT, "%08x", nodeNum)

    /** Compact age for the panel ("now", "12m", "3h", "2d"), falling back to a date for old history. */
    private fun formatMessageTime(timestamp: Long): String {
        if (timestamp <= 0) return "—"
        val delta = System.currentTimeMillis() - timestamp
        return when {
            delta < MINUTE_MS -> "now"
            delta < HOUR_MS -> "${delta / MINUTE_MS}m"
            delta < DAY_MS -> "${delta / HOUR_MS}h"
            delta < WEEK_MS -> "${delta / DAY_MS}d"
            else -> MESSAGE_DATE_FORMAT.format(Instant.ofEpochMilli(timestamp))
        }
    }

    private fun statusFile(): File {
        val runtimeDir = System.getenv("XDG_RUNTIME_DIR")
        val dir =
            if (runtimeDir.isNullOrBlank()) {
                File(desktopDataDir(), "run")
            } else {
                File(runtimeDir, "jentastic")
            }
        return File(dir, FILE_NAME)
    }

    companion object {
        private const val SCHEMA_VERSION = 2
        private const val FILE_NAME = "status.json"
        private const val HEARTBEAT_MS = 5_000L

        /** Firmware reports 0 or 101 for "unknown", so only 1..100 is a real battery reading. */
        private val BATTERY_RANGE = 1..100

        private const val MAX_CHANNELS = 5
        private const val MAX_PREVIEW_CHARS = 140
        private const val CHANNEL_QUERY_TIMEOUT_MS = 4_000L

        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 86_400_000L
        private const val WEEK_MS = 604_800_000L

        private val MESSAGE_DATE_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("dd MMM", Locale.getDefault()).withZone(ZoneId.systemDefault())
    }
}
