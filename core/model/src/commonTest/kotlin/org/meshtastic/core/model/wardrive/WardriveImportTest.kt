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
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WardriveImportTest {
    private val meshtastic =
        WardrivePacket(
            sessionId = 4,
            time = 1_700_000_000_123,
            latitude = 48.5,
            longitude = 9.25,
            altitude = 412.0,
            accuracy = 3.5f,
            speed = 1.25f,
            bearing = 90f,
            fixAgeMillis = 800,
            fromNum = 0xA1B2C3D4.toInt(),
            toNum = -1,
            packetId = 0xFEEDF00D.toInt(),
            portNum = 70,
            channel = 2,
            encrypted = true,
            relayNode = 0x3F,
            hopStart = 3,
            hopLimit = 2,
            hopsAway = 1,
            rssi = -97,
            snr = -4.25f,
            remoteSnr = 6.5f,
            frequencyError = -1200.5f,
            codingRate = 5,
            sfTier = 0x27,
        )

    private val jenCore =
        WardrivePacket(
            sessionId = 4,
            time = 1_700_000_005_000,
            latitude = -33.9,
            longitude = 151.2,
            fixAgeMillis = 20_000,
            kind = WardriveKind.JENCORE,
            rssi = -110,
            jcRoute = 1,
            jcPayload = 4,
            jcPath = "a1b2",
            jcPathHashSize = 2,
            jcSender = "c3",
            jcName = "Roof \"north\", 2",
        )

    @Test
    fun `what the export writes is read back the same`() {
        val result = assertNotNull(WardriveImport.fromGeoJson(WardriveExport.toGeoJson(listOf(meshtastic, jenCore))))
        // The session id is not in the file; the importer hands the packets over without one.
        assertEquals(listOf(meshtastic.copy(sessionId = 0), jenCore.copy(sessionId = 0)), result.packets)
        assertEquals(0, result.skipped)
        assertEquals(0, result.estimates)
    }

    @Test
    fun `a packet without a position was never in the file`() {
        val noFix = meshtastic.copy(latitude = null, longitude = null, fixAgeMillis = null)
        val result = assertNotNull(WardriveImport.fromGeoJson(WardriveExport.toGeoJson(listOf(noFix, jenCore))))
        assertEquals(1, result.packets.size)
    }

    @Test
    fun `estimates and foreign features are counted and not stored`() {
        val text =
            """{"type":"FeatureCollection","features":[
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.0,48.0]},"properties":{"type":"estimate","source":"0x3F"}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.0,48.0]},"properties":{"name":"a pub"}},
            {"type":"Feature","geometry":{"type":"LineString","coordinates":[[9.0,48.0],[9.1,48.1]]},"properties":{"type":"packet","time_ms":5}},
            {"type":"Feature","geometry":{"type":"Point","coordinates":[9.0,48.0]},"properties":{"type":"packet","time_ms":5,"rssi_dbm":-90,"fix":"ok"}}
            ]}"""
        val result = assertNotNull(WardriveImport.fromGeoJson(text))
        assertEquals(1, result.estimates)
        assertEquals(2, result.skipped)
        val packet = result.packets.single()
        assertEquals(-90, packet.rssi)
        // An older file without the fix age keeps the fix it claimed to have.
        assertEquals(WardriveFix.OK, packet.fixState)
    }

    @Test
    fun `text that is not a feature collection is refused`() {
        assertNull(WardriveImport.fromGeoJson("time_ms,fix,latitude"))
        assertNull(WardriveImport.fromGeoJson("{\"type\":\"Feature\"}"))
        assertNull(WardriveImport.fromGeoJson("[1,2,3]"))
    }
}
