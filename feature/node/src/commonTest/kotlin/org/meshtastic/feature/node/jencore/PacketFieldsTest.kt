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

import androidx.compose.ui.graphics.Color
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.encodeUtf8
import org.meshtastic.core.model.MeshCoreCompanionFrames
import org.meshtastic.core.model.MeshCoreFrameParser
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.MeshCoreIdentity
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.proto.Data
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PacketFieldsTest {
    private val me = MeshCoreIdentity.fromSeed(ByteArray(32) { (it + 1).toByte() })

    private fun raw(frame: okio.ByteString, kind: RawTunnelKind, time: Long = 1_000) = RawTunnelPacket(
        uuid = "u$time",
        logUuid = null,
        receivedDate = time,
        kind = kind,
        sequence = 0,
        frame = frame,
        meshCore = if (kind == RawTunnelKind.MESHCORE) MeshCoreFrameParser.parse(frame) else null,
        rssi = -95,
        snr = 4f,
        frequencyError = null,
        codingRate = null,
        fromNum = 1,
        channel = 0,
    )

    private fun meshtastic(time: Long = 2_000) = MeshLog(
        uuid = "m$time",
        message_type = "Packet",
        received_date = time,
        raw_message = "",
        fromRadio =
        FromRadio.Builder()
            .packet(
                MeshPacket.Builder()
                    .from(0x1a2b3c4d)
                    .to(-1)
                    .hop_start(3)
                    .hop_limit(1)
                    .decoded(
                        Data.Builder().portnum(PortNum.TEXT_MESSAGE_APP).payload("hola".encodeUtf8()).build(),
                    )
                    .build(),
            )
            .build(),
        rssi = -70,
    )

    @Test
    fun `an advert's fields point at the right bytes`() {
        val frame = MeshCoreCompanionFrames.advert(me, 1_764_950_000L, "Ditto", 40_416_800, -3_703_800, zeroHop = true)
        val fields = packetFields(raw(frame, RawTunnelKind.MESHCORE).toPacketRow()).associateBy { it.name }

        assertEquals(0 to 1, fields.getValue("header").let { it.offset to it.length })
        assertEquals(me.publicKey.hex(), fields.getValue("public_key").value)
        assertEquals(2, fields.getValue("public_key").offset)
        assertEquals("1764950000", fields.getValue("timestamp").value)
        assertEquals(64, fields.getValue("signature").length)
        assertEquals("40.416800, -3.703800", fields.getValue("location").value)
        assertEquals("Ditto", fields.getValue("name").value)
        assertEquals(frame.size, fields.getValue("name").let { it.offset!! + it.length })
    }

    @Test
    fun `a Reticulum announce row has its type name and checks`() {
        val row = raw(ANNOUNCE.decodeHex(), RawTunnelKind.RNODE).toPacketRow()

        assertEquals("ANNOUNCE", row.typeLabel)
        assertEquals("Ditto", row.senderName)
        assertEquals(0, row.hopCount)
        val fields = packetFields(row).associateBy { it.name }
        assertEquals("true", fields.getValue("signature_valid").value)
        assertEquals("Ditto", fields.getValue("app_data").value)
        assertEquals(19, fields.getValue("public_key").offset)
    }

    @Test
    fun `a Meshtastic log becomes a row with port hops and text`() {
        val row = meshtastic().toMeshtasticRow()!!

        assertEquals(PacketSource.MESHTASTIC, row.source)
        assertEquals("TEXT_MESSAGE_APP", row.typeLabel)
        assertEquals(2, row.hopCount)
        assertEquals("hola", row.convertedText)
        assertEquals("!1a2b3c4d", row.fromText(MeshCoreHashNames.from(emptyList())))
        assertEquals("^all", row.toText(MeshCoreHashNames.from(emptyList())))
    }

    @Test
    fun `protocol type signal and time filters narrow the list`() {
        val names = MeshCoreHashNames.from(emptyList())
        val rows =
            listOf(
                meshtastic(time = 10_000).toMeshtasticRow()!!,
                raw(ANNOUNCE.decodeHex(), RawTunnelKind.RNODE, time = 1_000).toPacketRow(),
            )
        fun keys(filter: PacketFilter) = rows.filteredBy(filter, names, now = 11_000).map { it.key }

        assertEquals(listOf("mt:m10000"), keys(PacketFilter(protocol = PacketProtocol.MESHTASTIC)))
        assertEquals(listOf("raw:u1000"), keys(PacketFilter(typeNames = setOf("ANNOUNCE"))))
        assertEquals(listOf("mt:m10000"), keys(PacketFilter(minRssi = -80)))
        assertEquals(listOf("mt:m10000"), keys(PacketFilter(windowMillis = 5_000)))
        assertEquals(listOf("TEXT_MESSAGE_APP" to 1, "ANNOUNCE" to 1).toSet(), rows.typeLabelCounts().toSet())
    }

    @Test
    fun `the table sorts by any column both ways`() {
        val rows =
            listOf(
                meshtastic(time = 10_000).toMeshtasticRow()!!,
                raw(ANNOUNCE.decodeHex(), RawTunnelKind.RNODE).toPacketRow(),
            )

        assertEquals(listOf(-95, -70), rows.sortedBy(PacketColumn.RSSI, descending = false).map { it.rssi })
        assertEquals(listOf(-70, -95), rows.sortedBy(PacketColumn.RSSI, descending = true).map { it.rssi })
    }

    @Test
    fun `the hex dump shows offsets hex and text`() {
        val dump = hexDump("4869212a00".decodeHex(), selected = null, highlight = Color.Yellow).text

        assertTrue(dump.startsWith("0000  48 69 21 2a 00 "), dump)
        assertTrue(dump.endsWith("Hi!*."), dump)
    }

    @Test
    fun `every packet lists what the radio measured`() {
        val row =
            raw(ANNOUNCE.decodeHex(), RawTunnelKind.RNODE)
                .toPacketRow()
                .copy(frequencyError = -850f, codingRate = 1, sfTier = 0x38)
        val fields = packetFields(row).associateBy { it.name }

        assertEquals("-95 dBm", fields.getValue("rssi").value)
        assertEquals("4/5", fields.getValue("coding_rate").value)
        assertEquals("SF8/T3", fields.getValue("sf_tier").value)
        assertTrue("frequency_error" in fields)
    }

    private companion object {
        const val ANNOUNCE =
            "0100fae321c442e3c9bdcd7a3e79d850e03c008f40c5adb68f25624ae5b214ea767a6ec94d829d3d7b5e1ad1ba6f3e2138" +
                "285f29acbae141bccaf0b22e1a94d34d0bc7361e526d0bfe12c89794bc9322966dd76ec60bc318e2c0f0d9084ab2aeac" +
                "f8006932fff037296675bede8a9fb98b095031a3dff3c9c0d52918275c92fc8afd5be2a67ef8d33402e904bdb6d7d830" +
                "f87eacc28e1dd1d8207f30e528c824a3015008d3270792c405446974746fc0"
    }
}
