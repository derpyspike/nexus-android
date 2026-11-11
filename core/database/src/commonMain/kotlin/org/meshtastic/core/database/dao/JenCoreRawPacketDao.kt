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
package org.meshtastic.core.database.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow
import org.meshtastic.core.database.entity.JenCoreRawPacket

@Dao
interface JenCoreRawPacketDao {
    @Insert suspend fun insert(packet: JenCoreRawPacket)

    @Query("SELECT * FROM jencore_raw_packet ORDER BY received_date DESC LIMIT :limit")
    fun observePackets(limit: Int): Flow<List<JenCoreRawPacket>>

    /** Latest ADVERT per MeshCore public key, newest first. */
    @Query(
        """
        SELECT * FROM jencore_raw_packet
        WHERE public_key IS NOT NULL
          AND rowid IN (
            SELECT MAX(rowid) FROM jencore_raw_packet
            WHERE public_key IS NOT NULL
            GROUP BY public_key
          )
        ORDER BY received_date DESC
        """,
    )
    fun observeContacts(): Flow<List<JenCoreRawPacket>>

    @Query("DELETE FROM jencore_raw_packet")
    suspend fun deleteAll()
}
