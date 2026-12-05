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
package org.meshtastic.core.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.ByteString
import org.koin.core.annotation.Single
import org.meshtastic.core.model.AdsbPosition
import org.meshtastic.core.model.AdsbStats
import org.meshtastic.core.model.AdsbTracker
import org.meshtastic.core.model.Aircraft
import org.meshtastic.core.repository.AdsbRepository
import org.meshtastic.core.repository.NodeRepository

/** Keeps the aircraft in memory. The receiving node's own position places a lone frame until a pair arrives. */
@Single
class AdsbRepositoryImpl(private val nodeRepository: NodeRepository) : AdsbRepository {
    private val lock = Mutex()
    private val tracker = AdsbTracker()
    private val _aircraft = MutableStateFlow<List<Aircraft>>(emptyList())
    private val _stats = MutableStateFlow(AdsbStats())

    override val aircraft: StateFlow<List<Aircraft>> = _aircraft.asStateFlow()
    override val stats: StateFlow<AdsbStats> = _stats.asStateFlow()

    override suspend fun receive(batch: ByteString, receivedAt: Long) {
        val receiver =
            nodeRepository.ourNodeInfo.value
                ?.takeIf { it.validPosition != null }
                ?.let { AdsbPosition(it.latitude, it.longitude) }
        lock.withLock {
            tracker.receive(batch, receivedAt, receiver)
            tracker.prune(receivedAt)
            _aircraft.value = tracker.aircraft(receivedAt)
            _stats.value = tracker.stats
        }
    }

    override suspend fun clear() {
        lock.withLock {
            tracker.clear()
            _aircraft.value = emptyList()
            _stats.value = tracker.stats
        }
    }
}
