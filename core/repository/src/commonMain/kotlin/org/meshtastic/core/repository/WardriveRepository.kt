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
package org.meshtastic.core.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.meshtastic.core.model.MeshCoreFrameInfo
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSession

/**
 * Wardrive sessions: while one is recording, every packet heard over the radio is stored with the phone's position.
 *
 * Sessions live in the database of the radio that was connected when they started.
 */
interface WardriveRepository {
    /** Id of the session being recorded, or null when idle. */
    val activeSessionId: StateFlow<Long?>

    /** Latest phone fix while recording, for the "do we have GPS" indicator; null when idle or before the first fix. */
    val lastFix: StateFlow<Location?>

    fun observeSessions(): Flow<List<WardriveSession>>

    fun observePackets(sessionId: Long): Flow<List<WardrivePacket>>

    suspend fun getPackets(sessionId: Long): List<WardrivePacket>

    /** Starts recording and returns the new session's id; a session already recording is returned as is. */
    suspend fun start(name: String): Long?

    suspend fun stop()

    suspend fun deleteSession(sessionId: Long)

    /**
     * Stores [packets] as a finished session called [name], spanning their first to their last time, and returns its
     * id; null when there is nothing to store or the database refused it. Their own ids and session id are ignored.
     */
    suspend fun importSession(name: String, packets: List<WardrivePacket>): Long?

    /**
     * Offers a just-received packet log row. Does nothing unless a session is recording. [meshCore] carries the parsed
     * frame for a raw JenCore tunnel row; [rawKind] says which family a raw tunnel row belongs to.
     */
    fun record(log: MeshLog, meshCore: MeshCoreFrameInfo? = null, rawKind: RawTunnelKind? = null)
}
