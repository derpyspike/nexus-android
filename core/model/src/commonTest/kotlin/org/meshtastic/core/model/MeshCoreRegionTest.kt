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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Keys, codes and channel hashes here were computed with Python's hashlib and hmac, not with the app. */
class MeshCoreRegionTest {
    @Test
    fun `region keys are SHA-256 of the hashtag name`() {
        assertEquals("b8a3e7c97042b82de9441e09f90281ab", MeshCoreRegion.hashtag("es").key.hex())
        assertEquals("b8a3e7c97042b82de9441e09f90281ab", MeshCoreRegion.hashtag("#es").key.hex())
        assertEquals("087150633bdeb5f04b480d2749bb274e", MeshCoreRegion.hashtag("es-centro").key.hex())
        assertEquals("7336808ae54c8c18578ff3888ca3c255", MeshCoreRegion.hashtag("de").key.hex())
        assertEquals("607ba3af778dac1cb22c41a5313d4b57", MeshCoreRegion.hashtag("de-sued").key.hex())
        assertEquals("e81567c824fa51c46542c62b813da68e", MeshCoreRegion.hashtag("europe").key.hex())
        assertEquals(
            listOf("#es", "#es-centro", "#de", "#de-sued", "#europe"),
            MESHCORE_KNOWN_REGIONS.map { it.name },
        )
    }

    @Test
    fun `transport codes match the reference HMAC`() {
        val payload = "11223344556677".decodeHex()

        assertEquals(0x0935, MeshCoreRegion.hashtag("es").transportCode(5, payload))
        assertEquals(0x5c62, MeshCoreRegion.hashtag("de-sued").transportCode(5, payload))
    }

    @Test
    fun `a scoped flood is matched to its region`() {
        val info = assertNotNull(MeshCoreFrameParser.parse("14350900000011223344556677".decodeHex()))

        assertEquals(0x0935, info.transportCode)
        assertEquals("#es", info.detectRegion()?.name)
    }

    @Test
    fun `unscoped and unknown codes name no region`() {
        assertNull(MeshCoreFrameParser.parse("14000000000011223344556677".decodeHex())?.detectRegion())
        assertNull(MeshCoreFrameParser.parse("14aaaa00000011223344556677".decodeHex())?.detectRegion())
        assertNull(MeshCoreFrameParser.parse("150011223344556677".decodeHex())?.transportCode)
    }

    @Test
    fun `the new hashtag channels have the reference hashes`() {
        val hashes = MESHCORE_KNOWN_CHANNELS.associate { it.name to it.hash }

        assertEquals(0xEF, hashes["#meshcore"])
        assertEquals(0xB3, hashes["#hamradio"])
        assertEquals(0x66, hashes["#madrid"])
        assertEquals(0x9F, hashes["#jokes"])
        assertEquals(0x59, hashes["#testing"])
        assertEquals("8886480d4b99f6882328d9068d0c6235", MeshCoreChannel.hashtag("#madrid").key.hex())
    }

    @Test
    fun `radio JC channels become MeshCore channels`() {
        val key = "00112233445566778899aabbccddeeff".decodeHex()

        assertEquals(MeshCoreChannel("Friends", key), MeshCoreChannel.fromRadioChannel("JC:Friends", key))
        assertEquals(MeshCoreChannel("Old", key), MeshCoreChannel.fromRadioChannel("MC:Old", key))
        // A 32-byte PSK with an empty second half is its first 16 bytes.
        val padded = (key.hex() + "00".repeat(16)).decodeHex()
        assertEquals(key, MeshCoreChannel.fromRadioChannel("JC:Friends", padded)?.key)
        // A hashtag without a usable PSK gets the hashtag key.
        val madrid = MeshCoreChannel.fromRadioChannel("JC:#madrid", "01".decodeHex())
        assertEquals(MeshCoreChannel.hashtag("#madrid"), madrid)
        assertNull(MeshCoreChannel.fromRadioChannel("LongFast", key))
        assertNull(MeshCoreChannel.fromRadioChannel("JC:Private", "01".decodeHex()))
        assertNull(MeshCoreChannel.fromRadioChannel("JC:", key))
    }

    @Test
    fun `known keys win over a radio channel with the same key`() {
        val radio = MeshCoreChannel("My public", "8b3387e9c5cdea6ac9e5edbaa115cd72".decodeHex())
        val own = MeshCoreChannel("Friends", "friends-key-0123".encodeUtf8())

        val channels = meshCoreChannelsWith(listOf(radio, own))

        assertEquals(MESHCORE_KNOWN_CHANNELS.size + 1, channels.size)
        assertEquals("Public", channels.first { it.key == radio.key }.name)
    }
}
