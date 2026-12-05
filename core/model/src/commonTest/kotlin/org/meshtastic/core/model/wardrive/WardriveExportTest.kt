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
package org.meshtastic.core.model.wardrive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WardriveExportTest {
    private val located =
        WardrivePacket(
            sessionId = 1,
            time = 1_000,
            latitude = 40.5,
            longitude = -3.25,
            fixAgeMillis = 500,
            fromNum = 0x1234ABCD,
            toNum = -1,
            packetId = -2,
            portNum = 1,
            relayNode = 0xAB,
            hopStart = 3,
            hopLimit = 1,
            hopsAway = 2,
            rssi = -97,
            snr = 4.5f,
        )
    private val noFix = WardrivePacket(sessionId = 1, time = 2_000, kind = WardriveKind.JENCORE, jcName = "A \"b\", c")

    @Test
    fun `csv has one row per packet and leaves unknown values empty`() {
        val lines = WardriveExport.toCsv(listOf(located, noFix)).trimEnd().split("\n")

        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("time_ms,fix,latitude,longitude,"))
        val columns = lines[0].split(",")
        val row = lines[1].split(",")
        assertEquals(columns.size, row.size)
        assertEquals("ok", row[columns.indexOf("fix")])
        assertEquals("!1234abcd", row[columns.indexOf("from")])
        assertEquals("!ffffffff", row[columns.indexOf("to")])
        assertEquals("4294967294", row[columns.indexOf("packet_id")])
        assertEquals("-97", row[columns.indexOf("rssi_dbm")])
        assertEquals("", row[columns.indexOf("frequency_error_hz")])
        assertEquals("0xAB", row[columns.indexOf("source")])
    }

    @Test
    fun `csv flags a packet heard without a fix and quotes awkward text`() {
        val row = WardriveExport.toCsv(listOf(noFix)).trimEnd().split("\n")[1]

        assertTrue(row.startsWith("2000,none,,,"))
        assertTrue(row.contains("\"A \"\"b\"\", c\""))
    }

    @Test
    fun `geojson draws located packets and estimates but not packets without a fix`() {
        val estimate =
            NamedEstimate(
                WardriveSource.Relay(0xAB),
                LocationEstimate(40.6, -3.3, 250.0, EstimateQuality.ROUGH, samples = 9, positions = 4),
            )

        val json = WardriveExport.toGeoJson(listOf(located, noFix), listOf(estimate))

        assertTrue(json.startsWith("{\"type\":\"FeatureCollection\",\"features\":["))
        assertEquals(2, Regex("\"type\":\"Feature\"").findAll(json).count())
        assertTrue(json.contains("\"coordinates\":[-3.25,40.5]"))
        assertTrue(json.contains("\"rssi_dbm\":-97"))
        assertTrue(json.contains("\"type\":\"estimate\",\"source\":\"0xAB\",\"radius_m\":250.0,\"quality\":\"rough\""))
        assertFalse(json.contains("jc_name"))
        assertFalse(json.contains("path_loss_exponent"))
    }

    @Test
    fun `source follows the packet kind`() {
        assertEquals(WardriveSource.Relay(0xAB), located.source)
        assertEquals(WardriveSource.Node(0x1234ABCD), located.copy(hopsAway = 0).source)
        assertEquals(null, located.copy(relayNode = null).source)
        val jc = noFix.copy(jcSender = "a1", jcPath = "0a0b0c0d", jcPathHashSize = 2)
        assertEquals(WardriveSource.JenCoreRelay("0c0d"), jc.source)
        assertEquals(WardriveSource.JenCoreSender("a1"), jc.copy(jcPath = "").source)
    }
}
