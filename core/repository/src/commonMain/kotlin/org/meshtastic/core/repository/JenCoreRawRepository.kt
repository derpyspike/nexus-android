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
package org.meshtastic.core.repository

import kotlinx.coroutines.flow.Flow
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.RawTunnelPacket

/** Store for reassembled JRAW frames and the MeshCore contacts learned from their ADVERTs. */
interface JenCoreRawRepository {
    fun observePackets(limit: Int = DEFAULT_LIMIT): Flow<List<RawTunnelPacket>>

    fun observeContacts(): Flow<List<RawTunnelContact>>

    suspend fun insert(packet: RawTunnelPacket)

    suspend fun deleteAll()

    companion object {
        const val DEFAULT_LIMIT = 500
    }
}
