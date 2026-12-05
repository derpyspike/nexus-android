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
import org.meshtastic.core.common.util.crc32
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NexusVaultParserTest {

    @Test
    fun `reads the current vault fields and validates the crc`() {
        val bytes = ByteArray(2711)
        "JenT".encodeToByteArray().copyInto(bytes, 0)
        putU32(bytes, 4, 75)
        putU64(bytes, 8, 0x1122334455667788L)
        putU64(bytes, 2350, 1L shl 4) // RAW_TUNNEL feature
        putU64(bytes, 2518 + 0, 0) // split mode byte starts here
        putU32(bytes, 2555 + 8 - 8, 0) // keep the compiler honest about offsets below
        // jen_config: rnode mode, tcp, ble, sf, jencore enabled, relay, path hash, reserved
        bytes[2555] = 1
        bytes[2556] = 1
        bytes[2557] = 0
        bytes[2558] = 7
        bytes[2559] = 1
        bytes[2560] = 1
        bytes[2561] = 3
        bytes[2703] = 64
        bytes[2704] = 64
        bytes[2705] = 8
        putU32(bytes, 2707, crc(bytes))

        val parsed = NexusVaultParser.parse(bytes)

        assertEquals(75, parsed?.version)
        assertEquals(true, parsed?.crcValid)
        assertTrue(parsed?.fields?.any { it.label == "Drop mask" && it.value == "0x1122334455667788" } == true)
        assertTrue(parsed?.fields?.any { it.label == "Feature mask" && it.value.contains("RAW_TUNNEL") } == true)
        assertTrue(parsed?.fields?.any { it.label == "JenCore" && it.value.contains("path hash 3") } == true)
    }

    @Test
    fun `renders a mask with the top bit set as unsigned hex`() {
        val bytes = ByteArray(2711)
        "JenT".encodeToByteArray().copyInto(bytes, 0)
        putU64(bytes, 8, -1L)
        putU32(bytes, 2707, crc(bytes))

        val dropMask = NexusVaultParser.parse(bytes)?.fields?.single { it.label == "Drop mask" }?.value

        assertEquals("0xFFFFFFFFFFFFFFFF", dropMask)
    }

    @Test
    fun `stops showing fields where a truncated vault ends`() {
        // Header (8) + drop mask (8) + ping mask (2) + JenTag flag (1), then cut 5 bytes into the 28-byte JenTag key.
        val bytes = ByteArray(24) { 0x55 }
        "JenT".encodeToByteArray().copyInto(bytes, 0)
        putU32(bytes, 4, 75)

        val parsed = NexusVaultParser.parse(bytes)
        val labels = parsed?.fields?.map { it.label }.orEmpty()

        assertTrue(parsed?.warning != null)
        assertEquals("JenTag enabled", labels.last())
        // Without the fix the leftover 0x55 bytes were read as later single-byte fields and shown as real values.
        assertTrue("Hop mask" !in labels && "Client always" !in labels)
    }

    @Test
    fun `rejects a file without the Nexus magic`() {
        val parsed = NexusVaultParser.parse(ByteArray(64))

        assertEquals(false, parsed?.crcValid)
        assertTrue(parsed?.warning?.contains("bad magic") == true)
    }

    private fun putU32(bytes: ByteArray, offset: Int, value: Int) {
        repeat(4) { bytes[offset + it] = (value ushr (8 * it)).toByte() }
    }

    private fun putU64(bytes: ByteArray, offset: Int, value: Long) {
        repeat(8) { bytes[offset + it] = (value ushr (8 * it)).toByte() }
    }

    private fun crc(bytes: ByteArray): Int {
        val copy = bytes.copyOf()
        return copy.copyOfRange(0, copy.size - 4).toByteString().crc32().toInt()
    }
}
