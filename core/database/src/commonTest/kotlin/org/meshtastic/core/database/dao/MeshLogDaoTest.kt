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
/*
 * Modified by Jentastic contributors in 2026; the git history has the details.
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

import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.meshtastic.core.database.DatabaseConstants.SQLITE_MAX_BIND_PARAMETERS
import org.meshtastic.core.database.MeshtasticDatabase
import org.meshtastic.core.database.entity.MeshLog
import org.meshtastic.core.database.getInMemoryDatabaseBuilder
import org.meshtastic.proto.PortNum
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

class MeshLogDaoTest {
    private lateinit var database: MeshtasticDatabase
    private lateinit var meshLogDao: MeshLogDao

    private val testFromNum = 42

    private fun logEntry(uuid: String, portNum: Int = PortNum.TELEMETRY_APP.value, time: Long) = MeshLog(
        uuid = uuid,
        message_type = "Packet",
        received_date = time,
        raw_message = "",
        fromNum = testFromNum,
        portNum = portNum,
    )

    /** Places [first] in a full bind-param chunk and [second] in the next chunk without inserting filler rows. */
    private fun crossChunkUuids(first: String, second: String): List<String> = buildList {
        add(first)
        repeat(SQLITE_MAX_BIND_PARAMETERS - 1) { add("missing-$it") }
        add(second)
    }

    @BeforeTest
    fun setUp() {
        database = getInMemoryDatabaseBuilder().build()
        meshLogDao = database.meshLogDao()
    }

    @AfterTest
    fun closeDb() {
        database.close()
    }

    @Test
    fun getLatestOfTypeReturnsTheNewestLogOfThatTypeOrNull() = runTest {
        meshLogDao.insert(logEntry("old-info", time = 100).copy(message_type = "MyInfo"))
        meshLogDao.insert(logEntry("new-info", time = 300).copy(message_type = "MyInfo"))
        meshLogDao.insert(logEntry("newer-packet", time = 400))

        assertEquals("new-info", meshLogDao.getLatestOfType("MyInfo").first()?.uuid)
        assertEquals(null, meshLogDao.getLatestOfType("Rebooted").first())
    }

    @Test
    fun getLogsFromPortReturnsOnePortNewestFirstUpToTheLimit() = runTest {
        meshLogDao.insert(logEntry("t-1", time = 100))
        meshLogDao.insert(logEntry("t-2", time = 200))
        meshLogDao.insert(logEntry("t-3", time = 300))
        meshLogDao.insert(logEntry("position", portNum = PortNum.POSITION_APP.value, time = 400))
        meshLogDao.insert(logEntry("other-node", time = 500).copy(fromNum = testFromNum + 1))

        val logs = meshLogDao.getLogsFromPort(testFromNum, PortNum.TELEMETRY_APP.value, 2).first()

        assertEquals(listOf("t-3", "t-2"), logs.map { it.uuid })
    }

    @Test
    fun testDeleteLogsByUuidAtomicRemovesAll() = runTest {
        meshLogDao.insert(logEntry("log-1", time = 100))
        meshLogDao.insert(logEntry("log-2", time = 200))
        meshLogDao.insert(logEntry("log-3", time = 300))

        val uuids =
            meshLogDao.getLogsFrom(testFromNum, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE).first().map { it.uuid }
        assertEquals(3, uuids.size)

        meshLogDao.deleteLogsByUuidAtomic(uuids)

        val remaining = meshLogDao.getLogsFrom(testFromNum, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE).first()
        assertTrue(remaining.isEmpty())
    }

    @Test
    fun testDeleteLogsByUuidAtomicEmptyListIsNoOp() = runTest {
        meshLogDao.insert(logEntry("log-1", time = 100))
        meshLogDao.insert(logEntry("log-2", time = 200))

        val before = meshLogDao.getLogsFrom(testFromNum, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE).first()
        assertEquals(2, before.size)

        meshLogDao.deleteLogsByUuidAtomic(emptyList())

        val after = meshLogDao.getLogsFrom(testFromNum, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE).first()
        assertEquals(2, after.size)
    }

    @Test
    fun testDeleteLogsByUuidAtomicCrossesChunkBoundary() = runTest {
        val firstUuid = "first-chunk"
        val secondUuid = "second-chunk"
        meshLogDao.insert(logEntry(firstUuid, time = 100))
        meshLogDao.insert(logEntry(secondUuid, time = 200))
        // Insert one log from a different fromNum that should survive the delete.
        val survivor =
            MeshLog(
                uuid = "survivor",
                message_type = "Packet",
                received_date = 0L,
                raw_message = "",
                fromNum = 999,
                portNum = PortNum.TELEMETRY_APP.value,
            )
        meshLogDao.insert(survivor)

        meshLogDao.deleteLogsByUuidAtomic(crossChunkUuids(firstUuid, secondUuid))

        val remaining = meshLogDao.getLogsFrom(testFromNum, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE).first()
        assertTrue(remaining.isEmpty(), "all selected logs should be deleted across the chunk boundary")

        val survivorStillPresent = meshLogDao.getLogsFrom(999, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE).first()
        assertEquals(1, survivorStillPresent.size, "unselected log from a different fromNum should remain")
    }

    @Test
    fun testGetLogsOnPortSpansNodesAndSkipsExcludedNode() = runTest {
        val traceroute = PortNum.TRACEROUTE_APP.value
        meshLogDao.insert(logEntry("ours", portNum = traceroute, time = 100).copy(fromNum = 0))
        meshLogDao.insert(logEntry("node-a", portNum = traceroute, time = 200))
        meshLogDao.insert(logEntry("node-b", portNum = traceroute, time = 300).copy(fromNum = 999))
        meshLogDao.insert(logEntry("other-port", time = 400))

        val logs = meshLogDao.getLogsOnPort(traceroute, excludeFromNum = 0, maxItem = Int.MAX_VALUE).first()

        assertEquals(listOf("node-b", "node-a"), logs.map { it.uuid })
    }

    @Test
    fun testDeleteLogsByUuidAtomicRollsBackEarlierChunkWhenLaterChunkFails() = runTest {
        val firstUuid = "first-chunk"
        val secondUuid = "failing-second-chunk"
        meshLogDao.insert(logEntry(firstUuid, time = 100))
        meshLogDao.insert(logEntry(secondUuid, time = 200))
        database.useWriterConnection {
            it.executeSQL(
                """
                CREATE TRIGGER fail_second_log_delete_chunk
                BEFORE DELETE ON log
                WHEN OLD.uuid = '$secondUuid'
                BEGIN
                    SELECT RAISE(ABORT, 'forced later-chunk delete failure');
                END
                """
                    .trimIndent(),
            )
        }
        assertFails { meshLogDao.deleteLogsByUuidAtomic(crossChunkUuids(firstUuid, secondUuid)) }

        val remaining = meshLogDao.getLogsFrom(testFromNum, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE).first()
        assertEquals(setOf(firstUuid, secondUuid), remaining.map { it.uuid }.toSet())
    }

    @Test
    fun testDeleteOlderThanRemovesAtMostTheLimit() = runTest {
        meshLogDao.insertIgnore(List(5) { logEntry("old-$it", time = 100L + it) })
        meshLogDao.insert(logEntry("new", time = 1_000))

        assertEquals(3, meshLogDao.deleteOlderThan(cutoffTimestamp = 500, limit = 3))

        val remaining = meshLogDao.getAllLogsSnapshot().map { it.uuid }
        assertEquals(2, remaining.count { it.startsWith("old-") })
        assertTrue("new" in remaining)
    }

    @Test
    fun testDeleteOlderThanDrainedInBatchesRemovesExactlyTheRowsBeforeTheCutoff() = runTest {
        val cutoff = 10_000L
        val limit = 4
        val survivors = mutableSetOf<String>()
        // Interleaved so insertion order does not line up with the cutoff.
        repeat(limit * 2 + 1) {
            meshLogDao.insert(logEntry("old-$it", time = cutoff - 1 - it))
            meshLogDao.insert(logEntry("new-$it", time = cutoff + it))
            survivors += "new-$it"
        }

        val deletedPerCall = mutableListOf<Int>()
        do {
            deletedPerCall += meshLogDao.deleteOlderThan(cutoff, limit)
        } while (deletedPerCall.last() == limit)

        assertEquals(listOf(limit, limit, 1), deletedPerCall)
        assertEquals(survivors, meshLogDao.getAllLogsSnapshot().map { it.uuid }.toSet())
    }

    @Test
    fun testGetLogsSnapshotPageTraversesEqualTimestampsWithoutDuplicates() = runTest {
        meshLogDao.insert(logEntry("log-a", time = 300))
        meshLogDao.insert(logEntry("log-c", time = 200))
        meshLogDao.insert(logEntry("log-b", time = 200))
        meshLogDao.insert(logEntry("log-a2", time = 100))

        val first =
            meshLogDao.getLogsSnapshotPage(
                testFromNum,
                PortNum.TELEMETRY_APP.value,
                beforeReceivedDate = null,
                beforeUuid = null,
                pageSize = 2,
            )
        val cursor = first.last()
        val second =
            meshLogDao.getLogsSnapshotPage(
                testFromNum,
                PortNum.TELEMETRY_APP.value,
                beforeReceivedDate = cursor.received_date,
                beforeUuid = cursor.uuid,
                pageSize = 2,
            )

        assertEquals(listOf("log-a", "log-c", "log-b", "log-a2"), (first + second).map { it.uuid })
    }

    @Test
    fun testGetLogsSnapshotReturnsMatchingLogs() = runTest {
        meshLogDao.insert(logEntry("log-1", portNum = PortNum.TELEMETRY_APP.value, time = 300))
        meshLogDao.insert(logEntry("log-2", portNum = PortNum.TELEMETRY_APP.value, time = 100))
        meshLogDao.insert(logEntry("log-3", portNum = PortNum.POSITION_APP.value, time = 200))

        val snapshot = meshLogDao.getLogsSnapshot(testFromNum, PortNum.TELEMETRY_APP.value, Int.MAX_VALUE)
        assertEquals(2, snapshot.size, "only telemetry logs should match")
        assertEquals(listOf("log-1", "log-2"), snapshot.map { it.uuid }, "telemetry logs in DESC order")
    }

    @Test
    fun testGetLogsByPortReturnsNewestFirstAcrossSenders() = runTest {
        meshLogDao.insert(logEntry("tr-1", portNum = PortNum.TRACEROUTE_APP.value, time = 100))
        meshLogDao.insert(logEntry("other", portNum = PortNum.POSITION_APP.value, time = 400))
        meshLogDao.insert(
            MeshLog(
                uuid = "tr-2",
                message_type = "Packet",
                received_date = 300,
                raw_message = "",
                fromNum = 77,
                portNum = PortNum.TRACEROUTE_APP.value,
            ),
        )

        val logs = meshLogDao.getLogsByPort(PortNum.TRACEROUTE_APP.value, 10).first()

        assertEquals(listOf("tr-2", "tr-1"), logs.map { it.uuid })
    }

    private fun radioLog(
        uuid: String,
        relayNode: Int?,
        hopsAway: Int?,
        rssi: Int?,
        fromNum: Int = testFromNum,
        snr: Float? = null,
        frequencyError: Float? = null,
        time: Long = 1_000,
    ) = MeshLog(
        uuid = uuid,
        message_type = "Packet",
        received_date = time,
        raw_message = "",
        fromNum = fromNum,
        rssi = rssi,
        snr = snr,
        frequencyError = frequencyError,
        relayNode = relayNode,
        hopsAway = hopsAway,
    )

    @Test
    fun relayTrafficAggregatesRadioPacketsPerRelayByte() = runTest {
        meshLogDao.insert(radioLog("a1", 0xAB, hopsAway = 0, rssi = -100, snr = 2f, frequencyError = 100f, time = 10))
        meshLogDao.insert(radioLog("a2", 0xAB, hopsAway = 2, rssi = -80, snr = 6f, frequencyError = 300f, time = 30))
        meshLogDao.insert(radioLog("a3", 0xAB, hopsAway = null, rssi = -90, time = 20))
        meshLogDao.insert(radioLog("b1", 0x10, hopsAway = 1, rssi = -70, time = 40))
        // Not heard over the radio (no RSSI, or the 0 an MQTT/own packet carries) and packets with no relay byte.
        meshLogDao.insert(radioLog("mqtt", 0xAB, hopsAway = null, rssi = 0))
        meshLogDao.insert(radioLog("local", 0xAB, hopsAway = null, rssi = null))
        meshLogDao.insert(radioLog("norelay", null, hopsAway = 0, rssi = -60))

        val stats = meshLogDao.getRelayTraffic(since = 0).first()

        assertEquals(listOf(0xAB, 0x10), stats.map { it.relayNode })
        val ab = stats.first()
        assertEquals(3, ab.count)
        assertEquals(1, ab.directCount)
        assertEquals(-90.0, ab.avgRssi)
        assertEquals(-100, ab.minRssi)
        assertEquals(-80, ab.maxRssi)
        assertEquals(4.0, ab.avgSnr)
        assertEquals(2f, ab.minSnr)
        assertEquals(6f, ab.maxSnr)
        assertEquals(200.0, ab.avgFrequencyError)
        assertEquals(30, ab.lastHeard)
        // A relay with no SNR or frequency-error reading reports null, never 0.
        assertEquals(null, stats.last().avgSnr)
        assertEquals(null, stats.last().avgFrequencyError)
    }

    @Test
    fun relayTrafficHonoursTheWindowStart() = runTest {
        meshLogDao.insert(radioLog("old", 0xAB, hopsAway = 0, rssi = -100, time = 10))
        meshLogDao.insert(radioLog("new", 0xAB, hopsAway = 0, rssi = -50, time = 500))

        val stats = meshLogDao.getRelayTraffic(since = 100).first()

        assertEquals(1, stats.single().count)
        assertEquals(-50, stats.single().minRssi)
    }

    @Test
    fun relayDirectSendersCountOnlyZeroHopPackets() = runTest {
        meshLogDao.insert(radioLog("d1", 0xAB, hopsAway = 0, rssi = -90, fromNum = 0x1AB))
        meshLogDao.insert(radioLog("d2", 0xAB, hopsAway = 0, rssi = -91, fromNum = 0x1AB))
        meshLogDao.insert(radioLog("r1", 0xAB, hopsAway = 1, rssi = -92, fromNum = 0x200))

        val senders = meshLogDao.getRelayDirectSenders(since = 0).first()

        assertEquals(listOf(Triple(0xAB, 0x1AB, 2)), senders.map { Triple(it.relayNode, it.nodeNum, it.count) })
    }
}
