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
/*
 * Modified by Jentastic contributors in 2026; the git history has the details.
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
package org.meshtastic.core.repository

import kotlinx.coroutines.flow.Flow
import org.meshtastic.core.model.ChannelTraffic
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.PortTraffic
import org.meshtastic.core.model.PortTrafficByNode
import org.meshtastic.core.model.RelayDirectSender
import org.meshtastic.core.model.RelayNodeTraffic
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.MyNodeInfo
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.Telemetry

/**
 * Repository interface for managing and retrieving logs from the database.
 *
 * This component provides access to the application's message log, telemetry history, and debug records. It supports
 * reactive queries for packets, telemetry data, and node-specific logs.
 *
 * This interface is shared across platforms via Kotlin Multiplatform (KMP).
 */
@Suppress("TooManyFunctions")
interface MeshLogRepository {
    /** Retrieves all [MeshLog]s in the database, up to [maxItem]. */
    fun getAllLogs(maxItem: Int = DEFAULT_MAX_LOGS): Flow<List<MeshLog>>

    /**
     * Emits every [MeshLog] once, oldest first, then completes. The logs are read a page at a time rather than held in
     * memory together.
     */
    fun readAllLogsInReceiveOrder(): Flow<MeshLog>

    /** Retrieves all [MeshLog]s in the database without any limit. */
    fun getAllLogsUnbounded(): Flow<List<MeshLog>>

    /** Retrieves all [MeshLog]s associated with a specific [nodeNum] and [portNum]. */
    fun getLogsFrom(nodeNum: Int, portNum: Int): Flow<List<MeshLog>>

    /** Retrieves up to [maxItem] logs for [portNum] across all senders, newest first. */
    fun getLogsByPort(portNum: PortNum, maxItem: Int = DEFAULT_MAX_LOGS): Flow<List<MeshLog>>

    /** Packet counts per sender, channel index/hash and encrypted flag. */
    fun getChannelTraffic(): Flow<List<ChannelTraffic>>

    /** Packet counts per port for one sender. */
    fun getPortTraffic(nodeNum: Int): Flow<List<PortTraffic>>

    /**
     * Packet counts per port and sender across all nodes. Encrypted packets are excluded because their port is unknown.
     */
    fun getPortTraffic(): Flow<List<PortTrafficByNode>>

    /** Radio-received packet totals and signal figures per relay byte, for packets received at or after [since]. */
    fun getRelayTraffic(since: Long): Flow<List<RelayNodeTraffic>>

    /** Zero-hop packets per relay byte and sender, the evidence for which node a relay byte belongs to. */
    fun getRelayDirectSenders(since: Long): Flow<List<RelayDirectSender>>

    /** Converted-to-Meshtastic JenCore packets, newest first. */
    fun getJenCoreLogs(limit: Int = DEFAULT_MAX_LOGS): Flow<List<MeshLog>>

    /** Retrieves all [MeshLog]s containing [MeshPacket]s for a specific [nodeNum]. */
    fun getMeshPacketsFrom(nodeNum: Int, portNum: Int = -1): Flow<List<MeshPacket>>

    /** Retrieves telemetry history for a specific node, automatically handling local node redirection. */
    fun getTelemetryFrom(nodeNum: Int): Flow<List<Telemetry>>

    /**
     * Retrieves all outgoing request logs for a specific [targetNodeNum] and [portNum].
     *
     * A request log is defined as an outgoing packet where `want_response` is true.
     */
    fun getRequestLogs(targetNodeNum: Int, portNum: PortNum): Flow<List<MeshLog>>

    /** Retrieves the request logs other nodes sent on [portNum], where `want_response` is true. */
    fun getInboundRequestLogs(portNum: PortNum): Flow<List<MeshLog>>

    /** Every request this app sent on [portNum] with `want_response` set, to any node, newest first. */
    fun getOutgoingRequestLogs(portNum: PortNum): Flow<List<MeshLog>>

    /** Every log other nodes sent on [portNum], requests and responses alike, newest first. */
    fun getRemoteLogsOnPort(portNum: PortNum): Flow<List<MeshLog>>

    /** Returns the cached [MyNodeInfo] from the system logs. */
    fun getMyNodeInfo(): Flow<MyNodeInfo?>

    /** Persists a new log entry to the database. */
    suspend fun insert(log: MeshLog)

    /** Clears all logs from the database. */
    suspend fun deleteAll()

    /** Deletes a specific log entry by its [uuid]. */
    suspend fun deleteLog(uuid: String)

    /** Deletes all logs associated with a specific [nodeNum] and [portNum]. */
    suspend fun deleteLogs(nodeNum: Int, portNum: Int)

    /** Deletes only local stats telemetry logs for [nodeNum], preserving other telemetry logs. */
    suspend fun deleteLocalStatsLogs(nodeNum: Int)

    /**
     * Prunes the log database based on the configured [retentionDays], which carries the [MeshLogRetention] sentinels:
     * [MeshLogRetention.KEEP_FOREVER] deletes nothing and [MeshLogRetention.ONE_HOUR] keeps only the last hour.
     */
    suspend fun deleteLogsOlderThan(retentionDays: Int)

    companion object {
        const val DEFAULT_MAX_LOGS = 5000
    }
}
