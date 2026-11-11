/*
 * Copyright (c) 2026 Meshtastic LLC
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

import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class MeshCoreFrameParserTest {

    @Test
    fun `parses a direct text destination and source hash`() {
        val frame = byteArrayOf(0x09, 0x00, 0x11, 0x22, 0x01, 0x02).toByteString()

        val parsed = assertNotNull(MeshCoreFrameParser.parse(frame))

        assertEquals(1, parsed.routeType)
        assertEquals(2, parsed.payloadType)
        assertEquals("11", parsed.destinationHash?.hex())
        assertEquals("22", parsed.senderHash?.hex())
    }

    @Test
    fun `parses the path with its encoded hash size`() {
        val frame = byteArrayOf(0x09, 0x41, 0xAA.toByte(), 0xBB.toByte(), 0x11, 0x22).toByteString()

        val parsed = assertNotNull(MeshCoreFrameParser.parse(frame))

        assertEquals(2, parsed.pathHashSize)
        assertEquals(1, parsed.pathHashes.size)
        assertEquals("aabb", parsed.pathHex)
    }

    @Test
    fun `parses an advert public key timestamp type and name`() {
        val pubKey = ByteArray(32) { (it + 1).toByte() }
        val payload =
            pubKey +
                byteArrayOf(0x78, 0x56, 0x34, 0x12) +
                ByteArray(64) +
                byteArrayOf(0x81.toByte()) +
                "Alice".encodeToByteArray()
        val frame = (byteArrayOf(((0x04 shl 2) or 0x01).toByte(), 0x00) + payload).toByteString()

        val parsed = assertNotNull(MeshCoreFrameParser.parse(frame))

        assertEquals(0x04, parsed.payloadType)
        assertEquals(1, parsed.nodeType)
        assertEquals("Alice", parsed.nodeName)
        assertEquals(0x12345678L, parsed.advertTimestamp)
        assertEquals(32, parsed.publicKey?.size)
    }

    @Test
    fun `parses a group text channel hash`() {
        val frame = byteArrayOf(0x15, 0x00, 0x33, 0x01, 0x02).toByteString()

        val parsed = assertNotNull(MeshCoreFrameParser.parse(frame))

        assertEquals(0x05, parsed.payloadType)
        assertEquals(0x33, parsed.channelHash)
    }
}
