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
import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The announce was built with Reticulum's own `RNS.Destination.announce` (identity bytes 0..63, time 1764950000). */
class ReticulumTest {
    @Test
    fun `an LXMF announce reads with its name aspect and a valid signature`() {
        val packet = assertNotNull(parseReticulumPacket(ANNOUNCE.decodeHex()))

        assertEquals("ANNOUNCE", packet.packetTypeName)
        assertEquals("SINGLE", packet.destinationTypeName)
        assertEquals("NONE", packet.contextName)
        assertEquals(0, packet.hops)
        assertNull(packet.transportId)
        assertEquals("fae321c442e3c9bdcd7a3e79d850e03c", packet.destinationHash?.hex())
        val announce = assertNotNull(packet.announce)
        assertEquals("lxmf.delivery", announce.aspect)
        assertEquals("Ditto", announce.displayName)
        assertEquals("aca31af0441d81dbec71e82da0b4b5f5", announce.identityHash.hex())
        assertEquals(1_764_950_000L, announce.emittedSeconds)
        assertTrue(announce.signatureValid)
        assertTrue(announce.destinationValid)
    }

    @Test
    fun `a changed byte breaks the signature a changed destination the hash check`() {
        val name = ANNOUNCE.decodeHex().toByteArray().also { it[it.size - 2] = 'x'.code.toByte() }
        assertFalse(parseReticulumPacket(name.toByteString())!!.announce!!.signatureValid)

        val destination = ANNOUNCE.decodeHex().toByteArray().also { it[2] = (it[2].toInt() xor 1).toByte() }
        val announce = parseReticulumPacket(destination.toByteString())!!.announce!!
        assertFalse(announce.destinationValid)
        assertFalse(announce.signatureValid)
    }

    @Test
    fun `a transported data packet gives the transport id and the context`() {
        val frame = ("5003" + "11".repeat(16) + "22".repeat(16) + "0a" + "deadbeef").decodeHex()

        val packet = assertNotNull(parseReticulumPacket(frame))

        assertEquals(1, packet.headerType)
        assertEquals(1, packet.transportType)
        assertEquals("DATA", packet.packetTypeName)
        assertEquals("SINGLE", packet.destinationTypeName)
        assertEquals(3, packet.hops)
        assertEquals("11".repeat(16), packet.transportId?.hex())
        assertEquals("22".repeat(16), packet.destinationHash?.hex())
        assertEquals("RESPONSE", packet.contextName)
        assertEquals("deadbeef", packet.data.hex())
        assertNull(packet.announce)
    }

    @Test
    fun `IFAC packets stay masked and impossible ones are refused`() {
        val masked = assertNotNull(parseReticulumPacket("8100aabbcc".decodeHex()))
        assertTrue(masked.ifac)
        assertNull(masked.destinationHash)
        assertNull(parseReticulumPacket("0180".decodeHex() + "00".repeat(17).decodeHex()))
        assertNull(parseReticulumPacket("0000aa".decodeHex()))
    }

    @Test
    fun `plain UTF-8 app data is a name too binary is not`() {
        assertEquals("Nodo Madrid", reticulumDisplayName("Nodo Madrid".encodeToByteArray().toByteString()))
        assertNull(reticulumDisplayName("00ff10".decodeHex()))
    }

    private operator fun okio.ByteString.plus(other: okio.ByteString) =
        (toByteArray() + other.toByteArray()).toByteString()

    private companion object {
        const val ANNOUNCE =
            "0100fae321c442e3c9bdcd7a3e79d850e03c008f40c5adb68f25624ae5b214ea767a6ec94d829d3d7b5e1ad1ba6f3e2138" +
                "285f29acbae141bccaf0b22e1a94d34d0bc7361e526d0bfe12c89794bc9322966dd76ec60bc318e2c0f0d9084ab2aeac" +
                "f8006932fff037296675bede8a9fb98b095031a3dff3c9c0d52918275c92fc8afd5be2a67ef8d33402e904bdb6d7d830" +
                "f87eacc28e1dd1d8207f30e528c824a3015008d3270792c405446974746fc0"
    }
}
