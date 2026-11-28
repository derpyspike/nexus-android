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
package org.meshtastic.core.data.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FromRadioDiagnosticsTest {

    @Test
    fun `reads frequency error and coding rate from the nested MeshPacket`() {
        val meshPacket = frequencyError(-123f) + varintField(CODING_RATE_FIELD, 3)

        val diagnostics = FromRadioDiagnostics.parse(fromRadio(meshPacket))

        assertEquals(-123f, diagnostics?.frequencyError)
        assertEquals(3, diagnostics?.codingRate)
    }

    @Test
    fun `reads the JenCore flags relay and path tail`() {
        val flags = 0x0001 or (1 shl 3) or (0x05 shl 5) or (1 shl 9) or (2 shl 11)
        val path = byteArrayOf(0x1A, 0x2B, 0x3C, 0x4D)
        val meshPacket =
            varintField(JENCORE_FLAGS_FIELD, flags) +
                varintField(JENCORE_RELAY_FIELD, 0xAB12) +
                lengthDelimitedField(JENCORE_PATH_FIELD, path)

        val diagnostics = FromRadioDiagnostics.parse(fromRadio(meshPacket))

        assertEquals(flags, diagnostics?.jenCoreFlags)
        assertEquals(0xAB12, diagnostics?.jenCoreRelayNode)
        assertEquals("1a2b3c4d", diagnostics?.jenCorePath?.hex())
    }

    @Test
    fun `accepts a JenCore path at the 24-byte firmware cap`() {
        val flags = 0x0001
        val meshPacket =
            varintField(JENCORE_FLAGS_FIELD, flags) + lengthDelimitedField(JENCORE_PATH_FIELD, ByteArray(24) { 1 })

        val diagnostics = FromRadioDiagnostics.parse(fromRadio(meshPacket))

        assertEquals(flags, diagnostics?.jenCoreFlags)
        assertEquals(24, diagnostics?.jenCorePath?.size)
    }

    @Test
    fun `ignores a JenCore path longer than the firmware cap`() {
        val flags = 0x0001
        val meshPacket =
            varintField(JENCORE_FLAGS_FIELD, flags) + lengthDelimitedField(JENCORE_PATH_FIELD, ByteArray(25) { 1 })

        val diagnostics = FromRadioDiagnostics.parse(fromRadio(meshPacket))

        assertEquals(flags, diagnostics?.jenCoreFlags)
        assertNull(diagnostics?.jenCorePath)
    }

    @Test
    fun `returns null when the firmware does not send the fields`() {
        assertNull(FromRadioDiagnostics.parse(fromRadio(varintField(1, 42))))
    }

    @Test
    fun `returns null for a truncated fixed32 field`() {
        val truncated = byteArrayOf(0xFB.toByte(), 0x03, 0x00, 0x00)

        assertNull(FromRadioDiagnostics.parse(fromRadio(truncated)))
    }

    @Test
    fun `rejects coding rates outside the documented range`() {
        val packet = frequencyError(12f) + varintField(CODING_RATE_FIELD, 8)

        val diagnostics = FromRadioDiagnostics.parse(fromRadio(packet))

        assertEquals(12f, diagnostics?.frequencyError)
        assertNull(diagnostics?.codingRate)
    }

    @Test
    fun `malformed input never throws`() {
        byteArrayOf(0x12, 0x7F, 0x01, 0x02).forEachIndexed { index, _ ->
            assertNull(FromRadioDiagnostics.parse(byteArrayOf(0x12, 0x7F).copyOf(index + 2)))
        }
        assertNull(FromRadioDiagnostics.parse(byteArrayOf(0x12, 0x00)))
        assertNull(FromRadioDiagnostics.parse(ByteArray(0)))
    }

    private fun fromRadio(meshPacket: ByteArray): ByteArray = byteArrayOf(0x12) + varint(meshPacket.size) + meshPacket

    private fun frequencyError(value: Float): ByteArray {
        val bits = value.toRawBits()
        return varint((FREQUENCY_ERROR_FIELD shl 3) or 5) +
            byteArrayOf(
                bits.toByte(),
                (bits shr 8).toByte(),
                (bits shr 16).toByte(),
                (bits shr 24).toByte(),
            )
    }

    private fun varintField(field: Int, value: Int): ByteArray = varint(field shl 3) + varint(value)

    private fun lengthDelimitedField(field: Int, value: ByteArray): ByteArray =
        varint((field shl 3) or 2) + varint(value.size) + value

    private fun varint(value: Int): ByteArray {
        var remaining = value
        val bytes = mutableListOf<Byte>()
        while (remaining and 0x7F.inv() != 0) {
            bytes += ((remaining and 0x7F) or 0x80).toByte()
            remaining = remaining ushr 7
        }
        bytes += remaining.toByte()
        return bytes.toByteArray()
    }

    private companion object {
        const val FREQUENCY_ERROR_FIELD = 63
        const val CODING_RATE_FIELD = 64
        const val JENCORE_FLAGS_FIELD = 65
        const val JENCORE_RELAY_FIELD = 66
        const val JENCORE_PATH_FIELD = 67
    }
}
