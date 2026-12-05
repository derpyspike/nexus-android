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
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Frames and expected values from "The 1090 Megahertz Riddle" (Junzi Sun), also checked with a Python decoder. */
class AdsbTest {
    private val ident = "8D4840D6202CC371C32CE0576098".decodeHex()
    private val even = "8D40621D58C382D690C8AC2863A7".decodeHex()
    private val odd = "8D40621D58C386435CC412692AD6".decodeHex()
    private val groundSpeed = "8D485020994409940838175B284F".decodeHex()
    private val airspeed = "8DA05F219B06B6AF189400CBC33F".decodeHex()

    private fun near(expected: Double, actual: Double?, within: Double = 1e-4) =
        assertTrue(actual != null && abs(expected - actual) < within, "expected $expected, got $actual")

    @Test
    fun `a whole frame has zero parity and the data alone gives the parity bytes`() {
        assertEquals(0, ModeS.parity(ident))
        assertEquals(0x576098, ModeS.parity(ident.substring(0, 11)))
    }

    @Test
    fun `identification gives the call sign`() {
        val message = assertIs<AdsbMessage.Identification>(ModeS.decode(ident))
        assertEquals(0x4840D6, message.icao)
        assertEquals("KLM1023", message.callsign)
    }

    @Test
    fun `airborne position gives the CPR halves and the altitude`() {
        val message = assertIs<AdsbMessage.AirbornePosition>(ModeS.decode(even))
        assertEquals(0x40621D, message.icao)
        assertEquals(38_000, message.altitudeFeet)
        assertEquals(false, message.odd)
        assertEquals(true, assertIs<AdsbMessage.AirbornePosition>(ModeS.decode(odd)).odd)
    }

    @Test
    fun `an even and odd pair gives the position at the newer frame`() {
        val e = assertIs<AdsbMessage.AirbornePosition>(ModeS.decode(even))
        val o = assertIs<AdsbMessage.AirbornePosition>(ModeS.decode(odd))

        val atEven = Cpr.global(e, o, evenNewer = true)
        near(52.2572021484375, atEven?.latitude)
        near(3.91937255859375, atEven?.longitude)
        val atOdd = Cpr.global(e, o, evenNewer = false)
        near(52.26578017412606, atOdd?.latitude)
        near(3.938912527901786, atOdd?.longitude)
    }

    @Test
    fun `one frame is placed near a reference`() {
        val e = assertIs<AdsbMessage.AirbornePosition>(ModeS.decode(even))

        val position = Cpr.local(e, AdsbPosition(52.258, 3.918))
        near(52.2572021484375, position.latitude)
        near(3.91937255859375, position.longitude)
    }

    @Test
    fun `longitude zones match the table`() {
        assertEquals(59, Cpr.longitudeZones(0.0))
        assertEquals(36, Cpr.longitudeZones(52.2572))
        assertEquals(2, Cpr.longitudeZones(87.0))
        assertEquals(1, Cpr.longitudeZones(-88.0))
    }

    @Test
    fun `velocity gives ground speed and track and vertical rate`() {
        val message = assertIs<AdsbMessage.Velocity>(ModeS.decode(groundSpeed))
        near(159.20113064925135, message.speedKnots)
        near(182.8803775528476, message.headingDegrees)
        assertEquals(-832, message.verticalRateFpm)
        assertEquals(false, message.airspeed)
    }

    @Test
    fun `velocity subtype 3 gives airspeed and heading`() {
        val message = assertIs<AdsbMessage.Velocity>(ModeS.decode(airspeed))
        near(375.0, message.speedKnots)
        near(243.984375, message.headingDegrees)
        assertEquals(-2304, message.verticalRateFpm)
        assertEquals(true, message.airspeed)
    }

    @Test
    fun `a flipped bit or a short frame or another format is not decoded`() {
        val flipped = ident.toByteArray().also { it[5] = (it[5].toInt() xor 1).toByte() }
        assertNull(ModeS.decode(okio.ByteString.of(*flipped)))
        assertNull(ModeS.decode(ident.substring(0, 11)))
        // DF11 all-call reply
        assertNull(ModeS.decode("5D4840D600000000000000000000".decodeHex()))
    }

    @Test
    fun `a batch splits into entries and drops a cut-off one`() {
        val batch = ("0000" + "B9" + ident.hex() + "2C01" + "80" + even.hex() + "0000").decodeHex()

        val entries = AdsbBatch.parse(batch)

        assertEquals(listOf(0, 300), entries.map { it.offsetMillis })
        assertEquals(listOf(-71, -128), entries.map { it.rssi })
        assertEquals(listOf(ident, even), entries.map { it.frame })
    }
}
