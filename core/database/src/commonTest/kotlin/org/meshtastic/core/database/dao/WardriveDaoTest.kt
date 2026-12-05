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
import org.meshtastic.core.database.entity.WardrivePacketEntity
import org.meshtastic.core.database.entity.WardriveSessionEntity
import org.meshtastic.core.database.getInMemoryDatabaseBuilder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class WardriveDaoTest {
    private lateinit var database: MeshtasticDatabase
    private lateinit var dao: WardriveDao

    @BeforeTest
    fun setUp() {
        database = getInMemoryDatabaseBuilder().build()
        dao = database.wardriveDao()
    }

    @AfterTest
    fun closeDb() {
        database.close()
    }

    private fun packet(sessionId: Long, time: Long, latitude: Double? = 40.0) = WardrivePacketEntity(
        sessionId = sessionId,
        time = time,
        latitude = latitude,
        longitude = latitude?.let { -3.0 },
        kind = "MESHTASTIC",
        fromNum = 1,
        toNum = -1,
        packetId = 5,
        portNum = 1,
        channel = 0,
        encrypted = false,
        rssi = -90,
    )

    @Test
    fun sessionsListNewestFirstWithTheirPacketCounts() = runTest {
        val first = dao.insertSession(WardriveSessionEntity(name = "first", startedAt = 100))
        val second = dao.insertSession(WardriveSessionEntity(name = "second", startedAt = 200))
        dao.insertPacket(packet(first, 110))
        dao.insertPacket(packet(first, 120, latitude = null))
        dao.insertPacket(packet(second, 210))

        val sessions = dao.observeSessions().first()

        assertEquals(listOf("second" to 1, "first" to 2), sessions.map { it.name to it.packetCount })
        // A packet heard without a fix is stored with NULL coordinates, not zeros.
        assertEquals(listOf(40.0, null), dao.getPackets(first).map { it.latitude })
    }

    @Test
    fun deletingASessionDeletesOnlyItsPackets() = runTest {
        val first = dao.insertSession(WardriveSessionEntity(name = "first", startedAt = 100))
        val second = dao.insertSession(WardriveSessionEntity(name = "second", startedAt = 200))
        dao.insertPacket(packet(first, 110))
        dao.insertPacket(packet(second, 210))

        dao.deleteSession(first)

        assertEquals(emptyList(), dao.getPackets(first))
        assertEquals(1, dao.getPackets(second).size)
        assertEquals(listOf("second"), dao.observeSessions().first().map { it.name })
    }

    @Test
    fun sessionsLeftOpenAreClosedAtTheirLastPacket() = runTest {
        val withPackets = dao.insertSession(WardriveSessionEntity(name = "a", startedAt = 100))
        val empty = dao.insertSession(WardriveSessionEntity(name = "b", startedAt = 300))
        val closed = dao.insertSession(WardriveSessionEntity(name = "c", startedAt = 400, endedAt = 450))
        dao.insertPacket(packet(withPackets, 150))
        dao.insertPacket(packet(withPackets, 180))

        dao.closeOpenSessions()

        val ended = dao.observeSessions().first().associate { it.id to it.endedAt }
        assertEquals(180L, ended[withPackets])
        assertEquals(300L, ended[empty])
        assertEquals(450L, ended[closed])
    }

    @Test
    fun endingASessionDoesNotMoveAnAlreadyClosedOne() = runTest {
        val id = dao.insertSession(WardriveSessionEntity(name = "a", startedAt = 100))

        dao.endSession(id, 500)
        dao.endSession(id, 900)

        assertEquals(500L, dao.observeSessions().first().single().endedAt)
    }
}
