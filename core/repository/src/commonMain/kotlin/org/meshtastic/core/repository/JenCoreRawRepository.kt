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
import kotlinx.coroutines.flow.emptyFlow
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.RawTunnelPacket

/** Store for reassembled JRAW frames and the MeshCore contacts learned from their ADVERTs. */
interface JenCoreRawRepository {
    fun observePackets(limit: Int = DEFAULT_LIMIT): Flow<List<RawTunnelPacket>>

    fun observeContacts(): Flow<List<RawTunnelContact>>

    /**
     * Each frame as it is stored, for code waiting on a reply. Frames that arrived before collecting are not replayed.
     */
    val incomingFrames: Flow<RawTunnelPacket>
        get() = emptyFlow()

    /** Stores a raw frame and, when it is an ADVERT, refreshes the contact it announces. */
    suspend fun insert(packet: RawTunnelPacket)

    suspend fun deleteAll()

    companion object {
        const val DEFAULT_LIMIT = 500

        /** Rows kept in the raw packet table; every insert prunes anything older. */
        const val MAX_RAW_PACKETS = 1000

        /** Contacts kept, most recently heard first; the oldest are dropped when a new one arrives. */
        const val MAX_CONTACTS = 500
    }
}
