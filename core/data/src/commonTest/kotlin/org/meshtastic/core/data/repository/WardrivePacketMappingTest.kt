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

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.data.repository.WardriveRepositoryImpl.Companion.toWardrivePacket
import org.meshtastic.core.model.MeshCoreFrameInfo
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.wardrive.WardriveFix
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.repository.Location
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WardrivePacketMappingTest {
    private fun packet(extra: MeshPacket.Builder.() -> Unit = {}) = MeshPacket.Builder()
        .also { wb ->
            wb.from = 0x1AB
            wb.to = -1
            wb.id = 77
            wb.relay_node = 0xCD
            wb.hop_start = 5
            wb.hop_limit = 3
            extra(wb)
        }
        .build()

    private fun log(packet: MeshPacket, type: String = "Packet", fromNum: Int = packet.from, rssi: Int? = -101) =
        MeshLog(
            uuid = "u",
            message_type = type,
            received_date = 0,
            raw_message = "",
            fromNum = fromNum,
            portNum = 1,
            fromRadio = FromRadio.Builder().also { wb -> wb.packet = packet }.build(),
            frequencyError = 120f,
            codingRate = 1,
            rssi = rssi,
            snr = 3.5f,
            channel = 2,
        )

    private val fix = Location(latitude = 40.5, longitude = -3.5, accuracyMeters = 4f, timeMillis = 9_000)

    @Test
    fun `a radio packet is stored with the fix and its age`() {
        val stored = assertNotNull(toWardrivePacket(log(packet()), null, sessionId = 9, now = 10_000, fix = fix))

        assertEquals(9, stored.sessionId)
        assertEquals(40.5, stored.latitude)
        assertEquals(1_000, stored.fixAgeMillis)
        assertEquals(WardriveFix.OK, stored.fixState)
        assertEquals(WardriveKind.MESHTASTIC, stored.kind)
        assertEquals(0x1AB, stored.fromNum)
        assertEquals(0xCD, stored.relayNode)
        assertEquals(5, stored.hopStart)
        assertEquals(2, stored.hopsAway)
        assertEquals(-101, stored.rssi)
        assertEquals(120f, stored.frequencyError)
        assertEquals(2, stored.channel)
    }

    @Test
    fun `a packet heard without a fix is kept and flagged`() {
        val stored = assertNotNull(toWardrivePacket(log(packet()), null, sessionId = 9, now = 10_000, fix = null))

        assertNull(stored.latitude)
        assertNull(stored.fixAgeMillis)
        assertEquals(WardriveFix.NONE, stored.fixState)
    }

    @Test
    fun `packets that were not heard over the radio are left out`() {
        val mqtt = packet { via_mqtt = true }
        assertNull(toWardrivePacket(log(mqtt), null, 9, 10_000, fix))
        assertNull(toWardrivePacket(log(packet(), fromNum = MeshLog.NODE_NUM_LOCAL), null, 9, 10_000, fix))
        assertNull(toWardrivePacket(log(packet(), rssi = 0), null, 9, 10_000, fix))
        assertNull(toWardrivePacket(log(packet(), rssi = null), null, 9, 10_000, fix))
        assertNull(toWardrivePacket(log(packet(), type = "NodeInfo"), null, 9, 10_000, fix))
    }

    @Test
    fun `a raw JenCore frame keeps its MeshCore fields and no Meshtastic addressing`() {
        val meshCore =
            MeshCoreFrameInfo(
                routeType = 1,
                payloadType = 4,
                pathHashSize = 1,
                pathHashes = listOf("0a".decodeHex(), "0b".decodeHex()),
                payload = ByteString.EMPTY,
                senderHash = "c1".decodeHex(),
                destinationHash = null,
                channelHash = null,
                publicKey = null,
                nodeName = "Hill",
                nodeType = 2,
                advertTimestamp = null,
            )
        val raw = log(packet(), type = "JRAW", fromNum = MeshLog.NODE_NUM_LOCAL, rssi = -88)

        val stored = assertNotNull(toWardrivePacket(raw, meshCore, 9, 10_000, fix))

        assertEquals(WardriveKind.JENCORE, stored.kind)
        assertEquals(0, stored.fromNum)
        assertNull(stored.relayNode)
        assertNull(stored.hopsAway)
        assertEquals("0a0b", stored.jcPath)
        assertEquals("c1", stored.jcSender)
        assertEquals("Hill", stored.jcName)
        assertEquals(-88, stored.rssi)
    }

    @Test
    fun `a raw RNode frame is stored as its own kind`() {
        val raw = log(packet(), type = "JRAW", fromNum = MeshLog.NODE_NUM_LOCAL, rssi = -95)

        val stored = assertNotNull(toWardrivePacket(raw, null, 9, 10_000, fix, rawKind = RawTunnelKind.RNODE))

        assertEquals(WardriveKind.RNODE, stored.kind)
        assertNull(stored.jcPath)
        assertEquals(-95, stored.rssi)
    }
}
