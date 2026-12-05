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
import kotlin.test.assertNull

// The payloads were built outside the app with OpenSSL (AES-128-ECB) and Python's hmac, following the MeshCore layout.
class MeshCoreGroupTextTest {
    private val publicMessage = "1107ec472da50d55833400b3c2df57ea0d333341b4c95fd569aad9c2bad4fd96e116a6".decodeHex()
    private val testMessage = "d9bf254090bc86663175800f716fd69e71a15f".decodeHex()
    private val noSeparator = "11818ac3af8089613cb1f40da187aec298d35d058ca2056647b9c270b0c7af06915ea8".decodeHex()

    @Test
    fun `AES matches the FIPS-197 example`() {
        val key = "000102030405060708090a0b0c0d0e0f".decodeHex().toByteArray()
        val cipher = "69c4e0d86a7b0430d8cdb78070b4c55a".decodeHex().toByteArray()

        assertEquals("00112233445566778899aabbccddeeff", Aes128.decryptEcb(key, cipher)?.toByteString()?.hex())
    }

    @Test
    fun `AES refuses a wrong key size or a partial block`() {
        assertNull(Aes128.decryptEcb(ByteArray(15), ByteArray(16)))
        assertNull(Aes128.decryptEcb(ByteArray(16), ByteArray(17)))
        assertNull(Aes128.decryptEcb(ByteArray(16), ByteArray(0)))
    }

    @Test
    fun `the known channels have the hashes MeshCore uses`() {
        // Keys and hashes worked out separately with Python's hashlib: key = sha256(name)[:16], hash = sha256(key)[0].
        assertEquals(
            listOf(
                "Public",
                "#test",
                "#bot",
                "#wardriving",
                "#b0b0t",
                "#meshcore",
                "#hamradio",
                "#madrid",
                "#jokes",
                "#testing",
            ),
            MESHCORE_KNOWN_CHANNELS.map { it.name },
        )
        assertEquals(
            listOf(0x11, 0xD9, 0xCA, 0x81, 0x7D, 0xEF, 0xB3, 0x66, 0x9F, 0x59),
            MESHCORE_KNOWN_CHANNELS.map { it.hash },
        )
        assertEquals("9cd8fcf22a47333b591d96a2b848b73f", MeshCoreChannel.hashtag("#test").key.hex())
        assertEquals("e3c26491e9cd321e3a6be50d57d54acf", MeshCoreChannel.hashtag("#wardriving").key.hex())
        assertEquals("a3c2e0b084b990c8633f822a6ef104a4", MeshCoreChannel.hashtag("#b0b0t").key.hex())
    }

    @Test
    fun `decodes a Public channel message with non-ASCII text`() {
        val message = decodeMeshCoreGroupText(publicMessage)

        assertEquals(MeshCoreGroupText("Public", 1_796_137_200, "Jenny", "hola Madrid ñ 💜"), message)
    }

    @Test
    fun `decodes a hashtag channel message`() {
        assertEquals(MeshCoreGroupText("#test", 1_796_137_201, "bot", "pong"), decodeMeshCoreGroupText(testMessage))
    }

    @Test
    fun `decodes the wardriving and b0b0t hashtag channels`() {
        val wardriving = "8165b4851ff7877cee0ee61447cd2f8ad935d6192b0066c1fc8143786a5caa7b93938f".decodeHex()
        val b0b0t = "7da48023423569357940dfb2cab51d87091389".decodeHex()

        assertEquals(
            MeshCoreGroupText("#wardriving", 1_796_140_000, "Ditto", "869.618 test"),
            decodeMeshCoreGroupText(wardriving),
        )
        assertEquals(MeshCoreGroupText("#b0b0t", 1_796_140_001, "b0b0t", "beep"), decodeMeshCoreGroupText(b0b0t))
    }

    @Test
    fun `text without a sender prefix keeps the whole line`() {
        val message = decodeMeshCoreGroupText(noSeparator)

        assertNull(message?.sender)
        assertEquals("no separator here", message?.text)
    }

    @Test
    fun `a changed byte fails the MAC and decodes to nothing`() {
        val bytes = publicMessage.toByteArray()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()

        assertNull(decodeMeshCoreGroupText(bytes.toByteString()))
    }

    @Test
    fun `an unknown channel and a short payload and a partial block decode to nothing`() {
        assertNull(decodeMeshCoreGroupText(publicMessage, channels = listOf(MeshCoreChannel.hashtag("#other"))))
        assertNull(decodeMeshCoreGroupText(publicMessage.substring(0, 18)))
        assertNull(decodeMeshCoreGroupText(publicMessage.substring(0, publicMessage.size - 1)))
    }
}
