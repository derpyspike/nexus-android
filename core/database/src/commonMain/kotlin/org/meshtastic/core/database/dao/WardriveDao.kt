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
package org.meshtastic.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow
import org.meshtastic.core.database.entity.WardrivePacketEntity
import org.meshtastic.core.database.entity.WardriveSessionEntity
import org.meshtastic.core.database.entity.WardriveSessionRow

@Dao
interface WardriveDao {
    @Insert suspend fun insertSession(session: WardriveSessionEntity): Long

    @Insert suspend fun insertPacket(packet: WardrivePacketEntity)

    @Insert suspend fun insertPackets(packets: List<WardrivePacketEntity>)

    /** Closes [id] if it is still open. */
    @Query("UPDATE wardrive_session SET ended_at = :endedAt WHERE id = :id AND ended_at IS NULL")
    suspend fun endSession(id: Long, endedAt: Long)

    /**
     * Closes every session left open by a process that died while recording, at its last packet's time or, with no
     * packet, at its start.
     */
    @Query(
        """
        UPDATE wardrive_session SET ended_at = COALESCE(
            (SELECT MAX(time) FROM wardrive_packet WHERE session_id = wardrive_session.id), started_at)
        WHERE ended_at IS NULL
        """,
    )
    suspend fun closeOpenSessions()

    @Query(
        """
        SELECT s.id, s.name, s.started_at, s.ended_at,
            (SELECT COUNT(*) FROM wardrive_packet p WHERE p.session_id = s.id) AS packet_count
        FROM wardrive_session s ORDER BY s.started_at DESC
        """,
    )
    fun observeSessions(): Flow<List<WardriveSessionRow>>

    @Query("SELECT * FROM wardrive_packet WHERE session_id = :sessionId ORDER BY id ASC")
    fun observePackets(sessionId: Long): Flow<List<WardrivePacketEntity>>

    @Query("SELECT * FROM wardrive_packet WHERE session_id = :sessionId ORDER BY id ASC")
    suspend fun getPackets(sessionId: Long): List<WardrivePacketEntity>

    @Query("DELETE FROM wardrive_session WHERE id = :id")
    suspend fun deleteSession(id: Long)
}
