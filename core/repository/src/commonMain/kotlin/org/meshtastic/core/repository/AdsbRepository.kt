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

import kotlinx.coroutines.flow.StateFlow
import okio.ByteString
import org.meshtastic.core.model.AdsbStats
import org.meshtastic.core.model.Aircraft

/**
 * Aircraft heard by an OxiMesh node in ADS-B mode (`SETADSB ON`), from the JRAW type 3 batches it sends. Live only:
 * nothing is stored, and everything is gone after a restart.
 */
interface AdsbRepository {
    /** Every aircraft heard in the last few minutes, latest first; screens decide what counts as stale. */
    val aircraft: StateFlow<List<Aircraft>>

    val stats: StateFlow<AdsbStats>

    /** Takes in one reassembled batch that arrived at [receivedAt] (epoch millis). */
    suspend fun receive(batch: ByteString, receivedAt: Long)

    suspend fun clear()
}
