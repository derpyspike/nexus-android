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
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.database.MeshtasticDatabase
import org.meshtastic.core.database.entity.JenCoreContact
import org.meshtastic.core.database.entity.asExternalModel
import org.meshtastic.core.database.getInMemoryDatabaseBuilder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JenCoreContactDaoTest {
    private lateinit var database: MeshtasticDatabase
    private lateinit var dao: JenCoreContactDao

    private fun contact(key: String, lastHeard: Long, name: String = "node-$key") =
        JenCoreContact(publicKey = key, name = name, lastHeard = lastHeard)

    @BeforeTest
    fun setUp() {
        database = getInMemoryDatabaseBuilder().build()
        dao = database.jenCoreContactDao()
    }

    @AfterTest
    fun closeDb() {
        database.close()
    }

    @Test
    fun aNewAdvertUpdatesTheSameContactInsteadOfAddingARow() = runTest {
        dao.upsertAndTrim(contact("aa", lastHeard = 100, name = "old name"), keep = 10)
        dao.upsertAndTrim(contact("aa", lastHeard = 200, name = "new name"), keep = 10)

        val rows = dao.observeContacts().first()

        assertEquals(listOf("aa" to "new name"), rows.map { it.publicKey to it.name })
        assertEquals(200L, rows.single().lastHeard)
    }

    @Test
    fun trimDropsTheLeastRecentlyHeardContacts() = runTest {
        dao.upsertAndTrim(contact("aa", lastHeard = 100), keep = 2)
        dao.upsertAndTrim(contact("bb", lastHeard = 200), keep = 2)
        // Hearing "aa" again makes "bb" the oldest.
        dao.upsertAndTrim(contact("aa", lastHeard = 300), keep = 2)
        dao.upsertAndTrim(contact("cc", lastHeard = 400), keep = 2)

        assertEquals(listOf("cc", "aa"), dao.observeContacts().first().map { it.publicKey })
    }

    @Test
    fun aStoredContactMapsBackToItsKeyAndPathHashes() {
        val model =
            JenCoreContact(
                publicKey = "0a0b",
                name = "relay",
                lastHeard = 5,
                senderHash = "0a",
                pathHex = "11223344",
                pathHashSize = 2,
                rssi = -90,
                snr = 0f,
            )
                .asExternalModel()

        assertEquals("0a0b".decodeHex(), model?.publicKey)
        assertEquals(listOf("1122".decodeHex(), "3344".decodeHex()), model?.pathHashes)
        // A real 0 dB SNR is a reading, not "absent".
        assertEquals(0f, model?.snr)
    }

    @Test
    fun aBackfilledContactWithoutAPathHasNoPathHashes() {
        val model = contact("0a0b", lastHeard = 5).asExternalModel()

        assertEquals(emptyList(), model?.pathHashes)
        assertNull(model?.rssi)
    }

    @Test
    fun aRowWithAnUnreadableKeyIsSkippedInsteadOfThrowing() {
        assertNull(contact("not-hex", lastHeard = 5).asExternalModel())
    }

    @Test
    fun whatTheAdvertSaidSurvivesStorage() = runTest {
        dao.upsertAndTrim(
            contact("aa", lastHeard = 100)
                .copy(
                    hashSize = 2,
                    routeType = 1,
                    advertTimestamp = 1_234L,
                    latitudeI = 40_416_800,
                    longitudeI = -3_703_800,
                ),
            keep = 10,
        )

        val stored = dao.observeContacts().first().single()

        assertEquals(2, stored.hashSize)
        assertEquals(1, stored.routeType)
        assertEquals(1_234L, stored.advertTimestamp)
        assertEquals(40_416_800, stored.latitudeI)
        assertEquals(-3_703_800, stored.longitudeI)
    }
}
