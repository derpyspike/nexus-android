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
package org.meshtastic.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow
import org.meshtastic.core.database.DatabaseConstants.SQLITE_MAX_BIND_PARAMETERS
import org.meshtastic.core.database.entity.MeshLog
import org.meshtastic.core.database.entity.MeshLogRow
import org.meshtastic.core.model.ChannelTraffic
import org.meshtastic.core.model.PortTraffic
import org.meshtastic.core.model.PortTrafficByNode
import org.meshtastic.core.model.RelayDirectSender
import org.meshtastic.core.model.RelayNodeTraffic

@Dao
@Suppress("TooManyFunctions")
interface MeshLogDao {

    companion object {
        /** Shared SQL for querying logs by from_num and port_num, used by both Flow and snapshot variants. */
        private const val LOGS_FROM_QUERY =
            """
            SELECT * FROM log
            WHERE from_num = :fromNum AND (:portNum = -1 OR port_num = :portNum)
            ORDER BY received_date DESC LIMIT :maxItem
            """
    }

    @Query("SELECT * FROM log ORDER BY received_date DESC LIMIT :maxItem")
    fun getAllLogs(maxItem: Int): Flow<List<MeshLog>>

    /** Returns up to [maxItem] logs for [portNum] across all senders, newest first. */
    @Query("SELECT * FROM log WHERE port_num = :portNum ORDER BY received_date DESC LIMIT :maxItem")
    fun getLogsByPort(portNum: Int, maxItem: Int): Flow<List<MeshLog>>

    /**
     * Returns up to [pageSize] logs after ([afterReceivedDate], [afterRowId]), oldest first. Equal received dates stay
     * in rowid order, which is the order a scan of the received_date index returns. Start from [Long.MIN_VALUE] for
     * both and continue from the last row returned.
     */
    @Query(
        """
        SELECT rowid AS log_rowid, * FROM log
        WHERE (received_date, rowid) > (:afterReceivedDate, :afterRowId)
        ORDER BY received_date ASC, rowid ASC
        LIMIT :pageSize
        """,
    )
    suspend fun getLogsInReceiveOrderAfter(afterReceivedDate: Long, afterRowId: Long, pageSize: Int): List<MeshLogRow>

    /**
     * Retrieves [MeshLog]s matching 'from_num' (nodeNum) and 'port_num' (PortNum).
     *
     * @param portNum If -1, returns all logs regardless of port. If 0, returns logs with port 0.
     */
    @Query(LOGS_FROM_QUERY)
    fun getLogsFrom(fromNum: Int, portNum: Int, maxItem: Int): Flow<List<MeshLog>>

    @Query("SELECT * FROM log WHERE jencore_flags IS NOT NULL ORDER BY received_date DESC LIMIT :limit")
    fun getJenCoreLogs(limit: Int): Flow<List<MeshLog>>

    @Query(
        """
        SELECT channel, encrypted, from_num AS nodeNum, COUNT(*) AS count
        FROM log WHERE type = 'Packet'
        GROUP BY channel, encrypted, from_num
        ORDER BY count DESC
        """,
    )
    fun getChannelTraffic(): Flow<List<ChannelTraffic>>

    @Query(
        """
        SELECT port_num AS portNum, COUNT(*) AS count
        FROM log WHERE type = 'Packet' AND encrypted = 0 AND from_num = :nodeNum
        GROUP BY port_num
        ORDER BY count DESC
        """,
    )
    fun getPortTraffic(nodeNum: Int): Flow<List<PortTraffic>>

    @Query(
        """
        SELECT port_num AS portNum, from_num AS nodeNum, COUNT(*) AS count
        FROM log WHERE type = 'Packet' AND encrypted = 0
        GROUP BY port_num, from_num
        ORDER BY count DESC
        """,
    )
    fun getAllPortTraffic(): Flow<List<PortTrafficByNode>>

    /**
     * Per-relay totals and signal figures for packets heard over the radio since [since] (epoch millis). A packet
     * without an RSSI reading came from MQTT or from this phone and says nothing about a relay, so it is left out.
     */
    @Query(
        """
        SELECT relay_node AS relayNode, COUNT(*) AS count,
            SUM(CASE WHEN hops_away = 0 THEN 1 ELSE 0 END) AS directCount,
            AVG(rssi) AS avgRssi, MIN(rssi) AS minRssi, MAX(rssi) AS maxRssi,
            AVG(snr) AS avgSnr, MIN(snr) AS minSnr, MAX(snr) AS maxSnr,
            AVG(frequency_error) AS avgFrequencyError,
            MIN(frequency_error) AS minFrequencyError, MAX(frequency_error) AS maxFrequencyError,
            MAX(received_date) AS lastHeard
        FROM log
        WHERE type = 'Packet' AND relay_node IS NOT NULL AND rssi IS NOT NULL AND rssi != 0
            AND received_date >= :since
        GROUP BY relay_node
        ORDER BY count DESC
        """,
    )
    fun getRelayTraffic(since: Long): Flow<List<RelayNodeTraffic>>

    /** Zero-hop packets per (relay byte, sender) since [since]; see [getRelayTraffic] for the radio-only filter. */
    @Query(
        """
        SELECT relay_node AS relayNode, from_num AS nodeNum, COUNT(*) AS count
        FROM log
        WHERE type = 'Packet' AND relay_node IS NOT NULL AND hops_away = 0 AND rssi IS NOT NULL AND rssi != 0
            AND received_date >= :since
        GROUP BY relay_node, from_num
        """,
    )
    fun getRelayDirectSenders(since: Long): Flow<List<RelayDirectSender>>

    /**
     * [getLogsFrom] for one port. Without the any-port branch SQLite walks the (from_num, port_num, received_date)
     * index newest first and stops at [maxItem], with no sort.
     */
    @Query(
        """
        SELECT * FROM log
        WHERE from_num = :fromNum AND port_num = :portNum
        ORDER BY received_date DESC LIMIT :maxItem
        """,
    )
    fun getLogsFromPort(fromNum: Int, portNum: Int, maxItem: Int): Flow<List<MeshLog>>

    /** The newest log of [type], or null. Re-runs on every log write, so it reads one row through its index. */
    @Query("SELECT * FROM log WHERE type = :type ORDER BY received_date DESC LIMIT 1")
    fun getLatestOfType(type: String): Flow<MeshLog?>

    /** Retrieves [MeshLog]s on 'port_num' (PortNum) from any node except [excludeFromNum]. */
    @Query(
        """
        SELECT * FROM log
        WHERE port_num = :portNum AND from_num != :excludeFromNum
        ORDER BY received_date DESC LIMIT :maxItem
        """,
    )
    fun getLogsOnPort(portNum: Int, excludeFromNum: Int, maxItem: Int): Flow<List<MeshLog>>

    @Insert suspend fun insert(log: MeshLog)

    /**
     * Snapshot + IGNORE-insert used by DatabaseMerger to carry telemetry/position/traceroute history across transports.
     * uuid is a unique string per row, so IGNORE is just belt-and-suspenders against a rare clash.
     */
    @Query("SELECT * FROM log")
    suspend fun getAllLogsSnapshot(): List<MeshLog>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(logs: List<MeshLog>)

    @Query("DELETE FROM log")
    suspend fun deleteAll()

    @Query("DELETE FROM log WHERE uuid = :uuid")
    suspend fun deleteLog(uuid: String)

    @Query("DELETE FROM log WHERE uuid IN (:uuids)")
    suspend fun deleteLogsByUuid(uuids: List<String>)

    @Query("DELETE FROM log WHERE from_num = :fromNum AND port_num = :portNum")
    suspend fun deleteLogs(fromNum: Int, portNum: Int)

    /**
     * Deletes at most [limit] logs received before [cutoffTimestamp] and returns how many it removed. Callers repeat it
     * until it removes fewer than [limit], so a retention pass never holds the write lock for the whole backlog.
     */
    @Query(
        """
        DELETE FROM log WHERE rowid IN (
            SELECT rowid FROM log WHERE received_date < :cutoffTimestamp LIMIT :limit
        )
        """,
    )
    suspend fun deleteOlderThan(cutoffTimestamp: Long, limit: Int): Int

    /**
     * Suspend snapshot variant of [getLogsFrom] for one-shot reads (no Flow observer overhead). Used when a caller
     * needs to read-then-process-then-delete in two steps — the selection requires Kotlin parsing so it stays outside
     * the delete transaction, but the delete itself is atomic (see [deleteLogsByUuidAtomic]).
     */
    @Query(LOGS_FROM_QUERY)
    suspend fun getLogsSnapshot(fromNum: Int, portNum: Int, maxItem: Int): List<MeshLog>

    /**
     * Returns one deterministic keyset page for bounded snapshot processing. [beforeReceivedDate] and [beforeUuid]
     * identify the last row of the previous page; null values start from the newest row.
     */
    @Query(
        """
        SELECT * FROM log
        WHERE from_num = :fromNum
          AND (:portNum = -1 OR port_num = :portNum)
          AND (
            :beforeReceivedDate IS NULL
            OR (received_date, uuid) < (:beforeReceivedDate, :beforeUuid)
          )
        ORDER BY received_date DESC, uuid DESC
        LIMIT :pageSize
        """,
    )
    suspend fun getLogsSnapshotPage(
        fromNum: Int,
        portNum: Int,
        beforeReceivedDate: Long?,
        beforeUuid: String?,
        pageSize: Int,
    ): List<MeshLog>

    /**
     * Atomically deletes all logs matching [uuids], chunking internally to stay under SQLite's bind-parameter limit.
     * The entire batch is all-or-nothing: a failure rolls back every chunk.
     */
    @Transaction
    suspend fun deleteLogsByUuidAtomic(uuids: List<String>) {
        if (uuids.isEmpty()) return
        for (chunk in uuids.chunked(SQLITE_MAX_BIND_PARAMETERS)) {
            deleteLogsByUuid(chunk)
        }
    }
}
