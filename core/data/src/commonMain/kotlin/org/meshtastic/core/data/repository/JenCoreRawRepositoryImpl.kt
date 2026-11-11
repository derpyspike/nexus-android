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
package org.meshtastic.core.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single
import org.meshtastic.core.database.DatabaseProvider
import org.meshtastic.core.database.entity.asEntity
import org.meshtastic.core.database.entity.asExternalModel
import org.meshtastic.core.database.entity.asRawTunnelContact
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.core.repository.JenCoreRawRepository

@Single
class JenCoreRawRepositoryImpl(
    private val dbManager: DatabaseProvider,
    private val dispatchers: CoroutineDispatchers,
) : JenCoreRawRepository {
    override fun observePackets(limit: Int): Flow<List<RawTunnelPacket>> = dbManager
        .observeCurrentDb { it.jenCoreRawPacketDao().observePackets(limit) }
        .map { rows -> rows.map { it.asExternalModel() } }
        .flowOn(dispatchers.io)

    override fun observeContacts(): Flow<List<RawTunnelContact>> = dbManager
        .observeCurrentDb { it.jenCoreRawPacketDao().observeContacts() }
        .map { rows -> rows.mapNotNull { it.asRawTunnelContact() } }
        .flowOn(dispatchers.io)

    override suspend fun insert(packet: RawTunnelPacket) {
        withContext(dispatchers.io) { dbManager.withDb { it.jenCoreRawPacketDao().insert(packet.asEntity()) } }
    }

    override suspend fun deleteAll() {
        withContext(dispatchers.io) { dbManager.withDb { it.jenCoreRawPacketDao().deleteAll() } }
    }
}
