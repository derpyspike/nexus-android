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
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Frames laid out by hand from MeshCore's `RepeaterMesh::sendNodeDiscoverReq` and `onControlDataRecv`. */
class MeshCoreDiscoverTest {
    private val key = "c0ffee".padEnd(64, '7')

    @Test
    fun `the request is a zero-hop control frame asking repeaters`() {
        assertEquals("2e0080044433221100000000", MeshCoreDiscover.request(0x11223344).hex())
    }

    @Test
    fun `an answer gives tag and node type and their SNR and the full key`() {
        val answer = assertNotNull(MeshCoreDiscover.readAnswer("2e0092f644332211$key".decodeHex()))

        assertEquals(0x11223344L, answer.tag)
        assertEquals(2, answer.nodeType)
        assertEquals(-2.5f, answer.snrThere)
        assertEquals(key, answer.publicKey.hex())
    }

    @Test
    fun `a tag with the top bit set stays positive`() {
        val answer = assertNotNull(MeshCoreDiscover.readAnswer("2e0092140100 00f0$key".replace(" ", "").decodeHex()))

        assertEquals(0xF0000001L, answer.tag)
        assertEquals(5f, answer.snrThere)
    }

    @Test
    fun `requests and relayed copies and short answers are not answers`() {
        assertNull(MeshCoreDiscover.readAnswer(MeshCoreDiscover.request(1)))
        assertNull(MeshCoreDiscover.readAnswer("2e01ab92f644332211$key".decodeHex()))
        assertNull(MeshCoreDiscover.readAnswer("2e0092f64433221100".decodeHex()))
    }
}
