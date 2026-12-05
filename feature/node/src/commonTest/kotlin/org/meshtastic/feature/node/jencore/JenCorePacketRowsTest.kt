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
package org.meshtastic.feature.node.jencore

import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.MeshCoreFrameParser
import org.meshtastic.core.model.MeshCoreGroupText
import org.meshtastic.core.model.MeshCoreHashMatch
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.proto.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JenCorePacketRowsTest {
    // GRP_TXT, flood, two 2-byte hops (a1b2, c3d4), then a Public channel payload built with OpenSSL.
    private val publicPayload = "1107ec472da50d55833400b3c2df57ea0d333341b4c95fd569aad9c2bad4fd96e116a6"
    private val groupFrame = ("15" + "42" + "a1b2c3d4" + publicPayload).decodeHex()

    private fun raw(frameHex: String, kind: RawTunnelKind = RawTunnelKind.MESHCORE, time: Long = 1_000) =
        frameHex.decodeHex().let { frame ->
            RawTunnelPacket(
                uuid = "u$time",
                logUuid = null,
                receivedDate = time,
                kind = kind,
                sequence = 0,
                frame = frame,
                meshCore = if (kind == RawTunnelKind.MESHCORE) MeshCoreFrameParser.parse(frame) else null,
                rssi = -90,
                snr = 5.5f,
                frequencyError = null,
                codingRate = 1,
                sfTier = 0x38,
                fromNum = 1,
                channel = 0,
            )
        }

    private fun contact(key: String, name: String, lastHeard: Long = 0) = RawTunnelContact(
        publicKey = key.decodeHex(),
        name = name,
        nodeType = 2,
        lastHeard = lastHeard,
        senderHash = null,
        pathHashes = emptyList(),
        rssi = null,
        snr = null,
    )

    private val hill = contact("a1b2ffff", "Hill")
    private val twinOne = contact("c3d40001", "Twin one")
    private val twinTwo = contact("c3d40002", "Twin two")
    private val names = MeshCoreHashNames.from(listOf(hill, twinOne, twinTwo))

    @Test
    fun `a raw Public channel frame is decoded with its path and hash size`() {
        val row = raw(groupFrame.hex()).toPacketRow()

        assertEquals(PacketSource.MESHCORE, row.source)
        assertEquals(PAYLOAD_GRP_TXT, row.payloadType)
        assertEquals(2, row.hashSize)
        assertEquals(listOf("a1b2", "c3d4"), row.path)
        assertTrue(row.isFlood)
        assertEquals("c3d4", row.lastRepeater)
        assertEquals(MeshCoreGroupText("Public", 1_796_137_200, "Jenny", "hola Madrid ñ 💜"), row.groupText)
        assertEquals("Jenny", row.senderName)
        assertEquals(groupFrame.size, row.frameSize)
    }

    @Test
    fun `a channel the app has no key for stays undecoded but keeps its hash`() {
        val row = raw("15" + "00" + "77" + "0000" + "00".repeat(16)).toPacketRow()

        assertNull(row.groupText)
        assertFalse(row.isDecoded)
        assertEquals(0x77, row.channelHash)
    }

    @Test
    fun `an RNode frame has no MeshCore fields`() {
        val row = raw("deadbeef", kind = RawTunnelKind.RNODE).toPacketRow()

        assertEquals(PacketSource.RNODE, row.source)
        assertNull(row.payloadType)
        assertNull(row.lastRepeater)
    }

    @Test
    fun `a converted packet takes route and hash size and path from the Nexus flags`() {
        // is-JenCore | flood (1 << 3) | GRP_TXT (5 << 5) | 2-byte hashes (1 << 9) | no region (7 << 11)
        val flags = 0x0001 or (1 shl 3) or (5 shl 5) or (1 shl 9) or (7 shl 11)
        val log =
            MeshLog("id", "Packet", 2_000, "", jenCoreFlags = flags, jenCoreRelayNode = 0, jenCorePath = "a1b2c3d4")

        val row = log.toPacketRow()

        assertEquals(PacketSource.CONVERTED, row.source)
        assertEquals(PAYLOAD_GRP_TXT, row.payloadType)
        assertEquals(ROUTE_FLOOD, row.routeType)
        assertEquals(2, row.hashSize)
        assertEquals(listOf("a1b2", "c3d4"), row.path)
        assertNull(row.relayNode)
        assertNull(row.regionIndex)
        assertNull(row.frameHex)
    }

    @Test
    fun `a hash resolves to a name only when exactly one contact has that prefix`() {
        assertEquals(MeshCoreHashMatch("Hill", 1), names.match("a1b2"))
        assertEquals(MeshCoreHashMatch(null, 2), names.match("c3d4"))
        assertEquals(MeshCoreHashMatch(null, 0), names.match("ffff"))
        assertEquals(MeshCoreHashMatch(null, 0), names.match(""))
    }

    @Test
    fun `the filter narrows by type and source readability and text`() {
        val group = raw(groupFrame.hex(), time = 3)
        val hidden = raw("15" + "00" + "77" + "0000" + "00".repeat(16), time = 2)
        val rnode = raw("deadbeef", kind = RawTunnelKind.RNODE, time = 1)
        val rows = listOf(group, hidden, rnode).map { it.toPacketRow() }
        fun keys(filter: PacketFilter) = rows.filteredBy(filter, names).map { it.key }

        assertEquals(listOf("raw:u3", "raw:u2", "raw:u1"), keys(PacketFilter()))
        assertEquals(listOf("raw:u3", "raw:u2"), keys(PacketFilter(types = setOf(PAYLOAD_GRP_TXT))))
        assertEquals(listOf("raw:u1"), keys(PacketFilter(sources = setOf(PacketSource.RNODE))))
        assertEquals(listOf("raw:u3"), keys(PacketFilter(decodedOnly = true)))
        assertEquals(listOf("raw:u3"), keys(PacketFilter(text = "MADRID")))
        assertEquals(listOf("raw:u3"), keys(PacketFilter(text = "hill")), "a path hash matches by its contact's name")
        assertEquals(listOf("raw:u3"), keys(PacketFilter(text = "c3d4")))
        assertEquals(listOf("raw:u3", "raw:u2"), keys(PacketFilter(text = "grp_txt")))
        assertEquals(listOf(PAYLOAD_GRP_TXT to 2), rows.payloadTypeCounts())
    }

    @Test
    fun `stats count types and hops repeaters senders and the hourly activity`() {
        val hour = 3_600_000L
        val now = 100 * hour
        val rows =
            listOf(
                raw(groupFrame.hex(), time = now - 10 * 60_000),
                raw(groupFrame.hex(), time = now - hour - 1),
                raw("15" + "00" + "77" + "0000" + "00".repeat(16), time = now - 2 * hour),
                raw("deadbeef", kind = RawTunnelKind.RNODE, time = now - 30 * hour),
            )
                .map { it.toPacketRow() }

        val stats = rows.trafficStats(now)

        assertEquals(4, stats.total)
        assertEquals(listOf(Counted(PAYLOAD_GRP_TXT, 3)), stats.byType)
        assertEquals(listOf(Counted(0, 1), Counted(2, 2)), stats.byHops)
        assertEquals(listOf(Counted(1, 1), Counted(2, 2)), stats.byHashSize)
        assertEquals(listOf(Counted("c3d4", 2)), stats.topRepeaters)
        assertEquals(listOf(Counted("Jenny", 2)), stats.topSenders)
        assertEquals(listOf(Counted("Public", 2), Counted("0x77", 1)), stats.byChannel)
        assertEquals(3, stats.groupTexts)
        assertEquals(2, stats.groupTextsDecoded)
        assertEquals(-90.0, stats.averageRssi)
        assertEquals(listOf(Counted(0x38, 4)), stats.bySfTier)
        assertEquals(ACTIVITY_HOURS, stats.activity.size)
        assertEquals(listOf(1, 1, 1), stats.activity.takeLast(3), "the 30-hour-old packet is outside the chart")
        assertEquals(3, stats.activity.sum())
        // 4 packets over 30 hours less 10 minutes.
        assertEquals(4 / (30.0 - 10.0 / 60), stats.perHour!!, 1e-9)
    }

    @Test
    fun `stats of nothing are empty and have no rate`() {
        val stats = emptyList<JenCorePacketRow>().trafficStats(now = 0)

        assertEquals(0, stats.total)
        assertNull(stats.oldest)
        assertNull(stats.perHour)
        assertNull(stats.averageRssi)
        assertTrue(stats.byType.isEmpty())
    }

    @Test
    fun `trace targets come from adverts first and then keyed JenCore nodes without duplicates`() {
        val old = contact("0a0b0c0d", "Old advert", lastHeard = 10)
        val new = contact("1a1b1c1d", "New advert", lastHeard = 20)
        fun node(num: Int, name: String, key: String, jenCore: Boolean = true) = Node(
            num = num,
            user =
            User.Builder()
                .also {
                    it.id = "!$num"
                    it.long_name = name
                    it.public_key = key.decodeHex()
                }
                .build(),
            isJenCore = jenCore,
            lastHeard = 7,
        )
        val nodes =
            listOf(
                node(1, "Zed", "2a2b2c2d"),
                node(2, "Amy", "3a3b3c3d"),
                node(3, "Same key as an advert", "1a1b1c1d"),
                node(4, "Not JenCore", "4a4b4c4d", jenCore = false),
                node(5, "Key too short", "5a5b"),
            )

        val targets = traceContacts(listOf(old, new), nodes)

        assertEquals(listOf("New advert", "Old advert", "Amy", "Zed"), targets.map { it.name })
        assertEquals("1a1b", targets.first().hashPrefix(2))
        assertEquals("1a1b1c1d", targets.first().hashPrefix(4))
        assertEquals(7_000L, targets.last().lastHeard)
        assertEquals(listOf("Amy"), targets.matching(" amy ").map { it.name })
        assertEquals(listOf("Zed"), targets.matching("2A2B").map { it.name })
        assertEquals(4, targets.matching("").size)
    }
}
