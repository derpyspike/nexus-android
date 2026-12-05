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

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.meshtastic.core.database.MeshtasticDatabase
import org.meshtastic.core.database.entity.JenCoreRawPacket
import org.meshtastic.core.database.getInMemoryDatabaseBuilder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class JenCoreRawPacketDaoTest {
    private lateinit var database: MeshtasticDatabase
    private lateinit var dao: JenCoreRawPacketDao

    private fun packet(uuid: String, receivedDate: Long) = JenCoreRawPacket(
        uuid = uuid,
        logUuid = uuid,
        receivedDate = receivedDate,
        type = 1,
        sequence = 0,
        frame = byteArrayOf(1),
    )

    @BeforeTest
    fun setUp() {
        database = getInMemoryDatabaseBuilder().build()
        dao = database.jenCoreRawPacketDao()
    }

    @AfterTest
    fun closeDb() {
        database.close()
    }

    @Test
    fun insertAndTrimKeepsOnlyTheNewestRows() = runTest {
        repeat(5) { dao.insertAndTrim(packet("p$it", receivedDate = 1_000L + it), keep = 3) }

        val survivors = dao.observePackets(limit = 10).first().map { it.uuid }

        assertEquals(listOf("p4", "p3", "p2"), survivors)
    }

    @Test
    fun trimFollowsInsertionOrderNotTheRadioClock() = runTest {
        // A radio with a clock far in the future must not pin its rows in the table forever.
        dao.insertAndTrim(packet("future", receivedDate = Long.MAX_VALUE / 2), keep = 2)
        dao.insertAndTrim(packet("a", receivedDate = 10L), keep = 2)
        dao.insertAndTrim(packet("b", receivedDate = 20L), keep = 2)

        val survivors = dao.observePackets(limit = 10).first().map { it.uuid }.toSet()

        assertEquals(setOf("a", "b"), survivors)
    }

    @Test
    fun insertBelowTheCapDeletesNothing() = runTest {
        repeat(3) { dao.insertAndTrim(packet("p$it", receivedDate = it.toLong()), keep = 1000) }

        assertEquals(3, dao.observePackets(limit = 10).first().size)
    }
}
