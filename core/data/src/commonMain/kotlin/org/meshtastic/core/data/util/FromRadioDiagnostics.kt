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
package org.meshtastic.core.data.util

import okio.ByteString.Companion.toByteString
import org.meshtastic.core.model.PacketDiagnostics

/**
 * Reads the Nexus-only `MeshPacket` fields that the upstream protobuf artifact does not declare.
 *
 * Wire decoding drops unknown fields, so by the time [MeshPacket] exists the values are gone. We therefore scan the raw
 * `FromRadio` bytes separately: field 2 is the nested `MeshPacket`, field 63 is `rx_frequency_error` (fixed32 float),
 * field 64 is `rx_coding_rate` (varint), 65-67 are the JenCore metadata and 68 is `rx_sf_tier` (varint, Nexus 2.8.301).
 * Every read is bounds-checked and malformed input yields null, so firmware that never sends these fields, or sends a
 * truncated packet, cannot break the receive path.
 */
internal object FromRadioDiagnostics {
    private const val FROM_RADIO_PACKET_FIELD = 2
    private const val MESH_PACKET_FREQUENCY_ERROR_FIELD = 63
    private const val MESH_PACKET_CODING_RATE_FIELD = 64
    private const val MESH_PACKET_JENCORE_FLAGS_FIELD = 65
    private const val MESH_PACKET_JENCORE_RELAY_FIELD = 66
    private const val MESH_PACKET_JENCORE_PATH_FIELD = 67
    private const val MESH_PACKET_SF_TIER_FIELD = 68

    /**
     * `MeshPacket.jc_path` is a `PB_BYTES_ARRAY_T(20)` since Nexus 2.8.301, which gave 4 bytes of the `FromRadio`
     * budget to `rx_sf_tier`; earlier 2.8 builds allowed 24. Both are accepted so older radios keep working; anything
     * longer is not path data we can trust. An oversized field is ignored without discarding the rest of the
     * diagnostics, so a future firmware change cannot turn every JenCore packet into an ordinary one.
     */
    private const val JENCORE_PATH_MAX_BYTES = 24
    private const val SF_TIER_MAX = 0xFF
    private const val WIRE_VARINT = 0
    private const val WIRE_FIXED64 = 1
    private const val WIRE_LENGTH_DELIMITED = 2
    private const val WIRE_FIXED32 = 5
    private const val MAX_VARINT_BYTES = 10
    private const val BITS_PER_BYTE = 7
    private const val LOW_BITS_MASK = 0x7F
    private const val WIRE_TYPE_MASK = 0x07
    private const val TAG_SHIFT = 3
    private const val CODING_RATE_MIN = 1
    private const val CODING_RATE_MAX = 7
    private const val BYTE_MASK = 0xFF
    private const val CONTINUATION_BIT = 0x80
    private const val SHIFT_BYTE_1 = 8
    private const val SHIFT_BYTE_2 = 16
    private const val SHIFT_BYTE_3 = 24
    private const val FOURTH_BYTE_INDEX = 3
    private const val RELAY_NODE_MASK = 0xFFFF

    @Suppress("ReturnCount")
    fun parse(bytes: ByteArray): PacketDiagnostics? {
        var offset = 0
        while (offset < bytes.size) {
            val (key, afterKey) = readVarint(bytes, offset, bytes.size) ?: return null
            offset = afterKey
            when (wireType(key)) {
                WIRE_VARINT -> offset = readVarint(bytes, offset, bytes.size)?.second ?: return null

                WIRE_FIXED64 -> offset += FIXED_64_BYTES

                WIRE_LENGTH_DELIMITED -> {
                    val (length, afterLength) = readVarint(bytes, offset, bytes.size) ?: return null
                    offset = afterLength
                    val end = offset + length.toInt()
                    if (length < 0 || end < offset || end > bytes.size) return null
                    if (tag(key) == FROM_RADIO_PACKET_FIELD) return parseMeshPacket(bytes, offset, end)
                    offset = end
                }

                WIRE_FIXED32 -> offset += FIXED_32_BYTES

                else -> return null
            }
            if (offset > bytes.size) return null
        }
        return null
    }

    @Suppress("ReturnCount")
    private fun parseMeshPacket(bytes: ByteArray, start: Int, end: Int): PacketDiagnostics? {
        var offset = start
        var frequencyError: Float? = null
        var codingRate: Int? = null
        var jenCoreFlags: Int? = null
        var jenCoreRelayNode: Int? = null
        var jenCorePath: okio.ByteString? = null
        var sfTier: Int? = null
        while (offset < end) {
            val (key, afterKey) = readVarint(bytes, offset, end) ?: return null
            offset = afterKey
            when (wireType(key)) {
                WIRE_VARINT -> {
                    val (value, afterValue) = readVarint(bytes, offset, end) ?: return null
                    offset = afterValue
                    when (tag(key)) {
                        MESH_PACKET_CODING_RATE_FIELD ->
                            codingRate = value.toInt().takeIf { it in CODING_RATE_MIN..CODING_RATE_MAX }

                        MESH_PACKET_JENCORE_FLAGS_FIELD -> jenCoreFlags = value.toInt()

                        MESH_PACKET_JENCORE_RELAY_FIELD -> jenCoreRelayNode = value.toInt() and RELAY_NODE_MASK

                        // Kept raw, out-of-range values included: RxSfTier flags them in the UI instead of hiding them.
                        MESH_PACKET_SF_TIER_FIELD -> sfTier = value.takeIf { it in 1..SF_TIER_MAX }?.toInt()
                    }
                }

                WIRE_FIXED64 -> offset += FIXED_64_BYTES

                WIRE_LENGTH_DELIMITED -> {
                    val (length, afterLength) = readVarint(bytes, offset, end) ?: return null
                    val fieldEnd = afterLength + length.toInt()
                    if (length < 0 || fieldEnd < afterLength || fieldEnd > end) return null
                    if (tag(key) == MESH_PACKET_JENCORE_PATH_FIELD && length.toInt() <= JENCORE_PATH_MAX_BYTES) {
                        jenCorePath = bytes.copyOfRange(afterLength, fieldEnd).toByteString()
                    }
                    // An oversized jc_path is skipped, not fatal: flags/relay and the RF diagnostics still apply.
                    offset = fieldEnd
                }

                WIRE_FIXED32 -> {
                    if (tag(key) == MESH_PACKET_FREQUENCY_ERROR_FIELD) {
                        if (offset + FIXED_32_BYTES > end) return null
                        frequencyError = Float.fromBits(readLittleEndianInt(bytes, offset))
                    }
                    offset += FIXED_32_BYTES
                }

                else -> return null
            }
            if (offset < start || offset > end) return null
        }
        return if (frequencyError != null || codingRate != null || jenCoreFlags != null || sfTier != null) {
            PacketDiagnostics(
                frequencyError = frequencyError,
                codingRate = codingRate,
                jenCoreFlags = jenCoreFlags,
                jenCoreRelayNode = jenCoreRelayNode,
                jenCorePath = jenCorePath,
                sfTier = sfTier,
            )
        } else {
            null
        }
    }

    /** Returns the value and the index just past it, or null for a malformed/truncated varint. */
    private fun readVarint(bytes: ByteArray, start: Int, end: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var offset = start
        var count = 0
        while (offset < end && count < MAX_VARINT_BYTES) {
            val byte = bytes[offset].toInt() and BYTE_MASK
            result = result or ((byte and LOW_BITS_MASK).toLong() shl shift)
            offset++
            count++
            if (byte and CONTINUATION_BIT == 0) return result to offset
            shift += BITS_PER_BYTE
        }
        return null
    }

    private fun readLittleEndianInt(bytes: ByteArray, offset: Int): Int = (bytes[offset].toInt() and BYTE_MASK) or
        ((bytes[offset + 1].toInt() and BYTE_MASK) shl SHIFT_BYTE_1) or
        ((bytes[offset + 2].toInt() and BYTE_MASK) shl SHIFT_BYTE_2) or
        ((bytes[offset + FOURTH_BYTE_INDEX].toInt() and BYTE_MASK) shl SHIFT_BYTE_3)

    private fun tag(key: Long): Int = (key ushr TAG_SHIFT).toInt()

    private fun wireType(key: Long): Int = (key and WIRE_TYPE_MASK.toLong()).toInt()

    private const val FIXED_32_BYTES = 4
    private const val FIXED_64_BYTES = 8
}
