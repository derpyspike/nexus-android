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

import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    private fun le32(value: Int) =
        byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())

    private fun advert(flags: Int, appData: ByteArray): okio.ByteString {
        val payload = ByteArray(32) { 7 } + le32(1_000) + ByteArray(64) + byteArrayOf(flags.toByte()) + appData
        return (byteArrayOf(((0x04 shl 2) or 0x01).toByte(), 0x00) + payload).toByteString()
    }

    @Test
    fun `parses an advert position in microdegrees with a southern and western sign`() {
        val frame = advert(flags = 0x92, appData = le32(-33_868_800) + le32(-70_650_000) + "Hill".encodeToByteArray())

        val parsed = assertNotNull(MeshCoreFrameParser.parse(frame))

        assertEquals(2, parsed.nodeType)
        assertEquals(-33_868_800, parsed.latitudeI)
        assertEquals(-70_650_000, parsed.longitudeI)
        assertEquals("Hill", parsed.nodeName)
    }

    @Test
    fun `an advert without the position flag has no position`() {
        val parsed = assertNotNull(MeshCoreFrameParser.parse(advert(flags = 0x81, appData = "Bob".encodeToByteArray())))

        assertNull(parsed.latitudeI)
        assertNull(parsed.longitudeI)
    }

    @Test
    fun `a position flag on a truncated advert yields no position`() {
        val parsed = assertNotNull(MeshCoreFrameParser.parse(advert(flags = 0x12, appData = byteArrayOf(1, 2, 3))))

        assertNull(parsed.latitudeI)
        assertNull(parsed.longitudeI)
    }

    private fun contact(
        lastHeard: Long = 0,
        advertTimestamp: Long? = null,
        latitudeI: Int? = null,
        longitudeI: Int? = null,
    ) = RawTunnelContact(
        publicKey = ByteArray(32).toByteString(),
        name = "c",
        nodeType = 2,
        lastHeard = lastHeard,
        senderHash = null,
        pathHashes = emptyList(),
        rssi = null,
        snr = null,
        advertTimestamp = advertTimestamp,
        latitudeI = latitudeI,
        longitudeI = longitudeI,
    )

    @Test
    fun `clock offset is the sender clock minus when we heard it`() {
        assertEquals(30L, contact(lastHeard = 1_000_000, advertTimestamp = 1_030).clockOffsetSeconds)
        assertEquals(-400L, contact(lastHeard = 1_000_000, advertTimestamp = 600).clockOffsetSeconds)
        assertNull(contact(lastHeard = 1_000_000).clockOffsetSeconds)
    }

    @Test
    fun `position is in degrees and zero zero counts as not set`() {
        assertEquals(40.4168 to -3.7038, contact(latitudeI = 40_416_800, longitudeI = -3_703_800).position)
        assertNull(contact(latitudeI = 0, longitudeI = 0).position)
        assertFalse(contact(latitudeI = 0, longitudeI = 0).hasInvalidPosition)
    }

    @Test
    fun `coordinates outside the globe are flagged instead of shown as a place`() {
        val bad = contact(latitudeI = 95_000_000, longitudeI = 10_000_000)

        assertNull(bad.position)
        assertTrue(bad.hasInvalidPosition)
    }

    @Test
    fun `parses a group text channel hash`() {
        val frame = byteArrayOf(0x15, 0x00, 0x33, 0x01, 0x02).toByteString()

        val parsed = assertNotNull(MeshCoreFrameParser.parse(frame))

        assertEquals(0x05, parsed.payloadType)
        assertEquals(0x33, parsed.channelHash)
    }
}
