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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Frames built by hand from MeshCore's `Mesh::createTrace` and `Mesh::onRecvPacket`. */
class MeshCoreTraceTest {
    @Test
    fun `a trace frame carries tag flags and hashes`() {
        val one = MeshCoreTrace.frame(0x01020304, listOf("aa".decodeHex(), "bb".decodeHex()))
        val two = MeshCoreTrace.frame(0x01020304, listOf("aabb".decodeHex(), "ccdd".decodeHex()))

        assertEquals("2600040302010000000000aabb", one?.hex())
        assertEquals("2600040302010000000001aabbccdd", two?.hex())
    }

    @Test
    fun `paths a trace cannot carry are refused`() {
        assertNull(MeshCoreTrace.frame(1, emptyList()))
        assertNull(MeshCoreTrace.frame(1, listOf("aabbcc".decodeHex())))
        assertNull(MeshCoreTrace.frame(1, listOf("aa".decodeHex(), "bbcc".decodeHex())))
        assertNull(MeshCoreTrace.frame(1, List(64) { "aa".decodeHex() }))
    }

    @Test
    fun `an overheard copy gives the SNR of each hop so far`() {
        val partial = assertNotNull(MeshCoreTrace.read("260128040302010000000000aabb".decodeHex()))
        val done = assertNotNull(MeshCoreTrace.read("260228f8040302010000000000aabb".decodeHex()))

        assertEquals(0x01020304L, partial.tag)
        assertEquals(listOf(10f), partial.snrs)
        assertFalse(partial.complete)
        assertEquals(listOf(10f, -2f), done.snrs)
        assertEquals(listOf("aa".decodeHex(), "bb".decodeHex()), done.hashes)
        assertTrue(done.complete)
        assertNull(MeshCoreTrace.read("150011223344556677".decodeHex()))
    }

    @Test
    fun `a round trip goes out reversed through the target and back`() {
        val key = "c0ffee00112233445566778899aabbccddeeff00112233445566778899aabbcc".decodeHex()
        val advertPath = listOf("1111".decodeHex(), "2222".decodeHex())

        assertEquals(
            listOf("2222", "1111", "c0ff", "1111", "2222"),
            MeshCoreTrace.roundTrip(key, advertPath).map { it.hex() },
        )
        assertEquals(listOf("c0"), MeshCoreTrace.roundTrip(key, emptyList()).map { it.hex() })
        // A 3-byte advert path is cut to 2 bytes, the widest a TRACE shares with it.
        assertEquals(
            listOf("1111", "c0ff", "1111"),
            MeshCoreTrace.roundTrip(key, listOf("111111".decodeHex())).map { it.hex() },
        )
    }
}
