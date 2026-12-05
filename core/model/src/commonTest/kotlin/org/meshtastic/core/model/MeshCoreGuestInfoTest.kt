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
package org.meshtastic.core.model

import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Answers laid out by hand as ZephCore's `RepeaterMesh::handleRequest` and its Cayenne LPP writer build them. */
class MeshCoreGuestInfoTest {
    private val tag = "78563412"

    @Test
    fun `owner info splits into version name and owner`() {
        val text = "v1.11.0-zc\nHill Repeater\nJenny in Madrid\nsecond line"
        val response = (tag + text.encodeUtf8().hex() + "000000").decodeHex()

        assertEquals(
            MeshCoreOwnerInfo("v1.11.0-zc", "Hill Repeater", "Jenny in Madrid\nsecond line"),
            MeshCoreOwnerInfo.read(response),
        )
        assertNull(MeshCoreOwnerInfo.read((tag + "0000").decodeHex()))
    }

    @Test
    fun `telemetry reads big-endian LPP records until the padding`() {
        // ch1 voltage 4.12 V, ch1 temperature -3.5 °C, ch2 humidity 55 %, then zero padding.
        val telemetry = MeshCoreTelemetry.read((tag + "0174019c0167ffdd02686e000000").decodeHex())

        assertFalse(telemetry.unreadable)
        assertEquals(listOf(LppKind.VOLTAGE, LppKind.TEMPERATURE, LppKind.HUMIDITY), telemetry.readings.map { it.kind })
        assertEquals(listOf(4.12, -3.5, 55.0), telemetry.readings.map { it.value })
        assertEquals(listOf(1, 1, 2), telemetry.readings.map { it.channel })
    }

    @Test
    fun `a GPS record and an unknown type are read as far as possible`() {
        // ch1 GPS 40.4168, -3.7038, 650.00 m; then type 0xEE, which no table has.
        val telemetry = MeshCoreTelemetry.read((tag + "0188062ac8ff6f5200fde801ee0102").decodeHex())

        val gps = telemetry.readings.single()
        assertEquals(40.4168, gps.latitude)
        assertEquals(-3.7038, gps.longitude)
        assertEquals(650.0, gps.value)
        assertTrue(telemetry.unreadable)
    }

    @Test
    fun `neighbours come with key prefix age and SNR`() {
        val response = tag + "0300" + "0200" + "aabbccddeeff" + "78000000" + "f6" + "112233445566" + "100e0000" + "1c"

        val neighbours = assertNotNull(MeshCoreNeighbours.read(response.decodeHex()))

        assertEquals(3, neighbours.total)
        assertEquals(
            listOf(
                MeshCoreNeighbour("aabbccddeeff".decodeHex(), 120, -2.5f),
                MeshCoreNeighbour("112233445566".decodeHex(), 3600, 7f),
            ),
            neighbours.neighbours,
        )
        assertNull(MeshCoreNeighbours.read((tag + "0300" + "0200" + "aabb").decodeHex()))
    }

    @Test
    fun `the neighbours request asks for one page newest first`() {
        assertEquals("000b00000006", MeshCoreNeighbourRequest.extra().toByteString().hex())
    }
}
