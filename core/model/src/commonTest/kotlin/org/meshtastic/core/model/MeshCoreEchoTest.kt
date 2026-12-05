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

import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MeshCoreEchoTest {
    private val channel = MeshCoreChannel.hashtag("#madrid")

    /** A GRP_TXT sealed the MeshCore way with the app's AES and HMAC, which [MeshCoreGroupTextTest] checks. */
    private fun groupFrame(text: String, header: String, path: String): ByteString {
        val plain = Buffer().writeIntLe(TIMESTAMP).writeByte(0).writeUtf8(text).readByteArray()
        val cipher = Aes128.encryptEcb(channel.key.toByteArray(), plain)!!.toByteString()
        val mac = cipher.hmacSha256(channel.key.toByteArray().copyOf(32).toByteString()).substring(0, 2)
        val payload = Buffer().writeByte(channel.hash).write(mac).write(cipher).readByteString()
        return Buffer().write((header + path).decodeHex()).write(payload).readByteString()
    }

    private fun packet(frame: ByteString, at: Long, rssi: Int) = RawTunnelPacket(
        uuid = at.toString(),
        logUuid = null,
        receivedDate = at,
        kind = RawTunnelKind.MESHCORE,
        sequence = 1,
        frame = frame,
        meshCore = MeshCoreFrameParser.parse(frame),
        rssi = rssi,
        snr = 5f,
        frequencyError = null,
        codingRate = null,
        fromNum = 1,
        channel = 0,
    )

    @Test
    fun `copies of one message fold into the first one heard`() {
        val text = "Hill: hola Madrid"
        val near = groupFrame(text, "15", "02a1b2")
        val far = groupFrame(text, "15", "04a1b2c3d4")
        val echoes =
            MeshCoreEchoes.from(
                listOf(packet(far, AT + 900, -110), packet(near, AT, -90)),
                listOf(channel),
            )

        val echo = echoes.find("hola Madrid", AT + 3_000)

        assertEquals("#madrid", echo?.channel)
        assertEquals("Hill", echo?.sender)
        assertEquals(2, echo?.copies)
        assertEquals(listOf("a1", "b2"), echo?.path?.map { it.hex() })
        assertEquals(4, echo?.longestPath)
        assertEquals(-90, echo?.rssi)
    }

    @Test
    fun `a message too far apart in time or unknown is not matched`() {
        val echoes = MeshCoreEchoes.from(listOf(packet(groupFrame("Hill: hi", "15", "00"), AT, -90)), listOf(channel))

        assertNull(echoes.find("hi", AT + MeshCoreEchoes.WINDOW_MILLIS + 1))
        assertNull(echoes.find("bye", AT))
        val noKey = MeshCoreEchoes.from(listOf(packet(groupFrame("Hill: hi", "15", "00"), AT, -90)), emptyList())
        assertNull(noKey.find("hi", AT))
    }

    private companion object {
        const val TIMESTAMP = 1_796_150_000
        const val AT = 1_796_150_000_000L
    }
}
