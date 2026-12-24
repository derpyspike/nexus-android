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

import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * One part of a Nexus daily telemetry (TELEDIA) message, as the firmware sends it on the Nexus channel
 * (`NexusTeleDia.cpp`): `TB:` then the message id (u16, little endian), a byte with the part number in the high nibble
 * and the part count minus one in the low nibble, then up to 220 bytes of the message. Older firmware sent the same
 * bytes after `TD:` in basE91. The parts of one message, joined in order, are one `NexusTeleDiaCodec` message.
 */
class TeleDiaPart(val messageId: Int, val part: Int, val partCount: Int, val data: ByteString) {
    override fun equals(other: Any?): Boolean = other is TeleDiaPart &&
        other.messageId == messageId &&
        other.part == part &&
        other.partCount == partCount &&
        other.data == data

    override fun hashCode(): Int = ((messageId * PRIME + part) * PRIME + partCount) * PRIME + data.hashCode()

    override fun toString(): String = "TeleDiaPart(msg=$messageId, $part/$partCount, ${data.size} B)"
}

private const val PREFIX_LENGTH = 3
private const val HEADER_LENGTH = 3
private const val BYTE_MASK = 0xFF
private const val NIBBLE_MASK = 0x0F
private const val NIBBLE_BITS = 4
private const val BYTE_BITS = 8
private const val PRIME = 31
private const val B91 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!#$%&()*+,./:;<=>?@[]^_`{|}~\""
private const val B91_BASE = 91
private const val B91_SPLIT = 88
private const val B91_MASK = 8191
private const val B91_SHORT = 13
private const val B91_LONG = 14
private const val SEVEN_BITS = 7

/** basE91 (Joachim Henke) as the firmware reads it; null on a character outside the alphabet. */
@Suppress("ReturnCount")
internal fun decodeBase91(text: String): ByteArray? {
    val out = ArrayList<Byte>(text.length)
    var bits = 0L
    var count = 0
    var pending = -1
    for (c in text) {
        val d = B91.indexOf(c)
        if (d < 0) return null
        if (pending < 0) {
            pending = d
            continue
        }
        pending += d * B91_BASE
        bits = bits or (pending.toLong() shl count)
        count += if ((pending and B91_MASK) > B91_SPLIT) B91_SHORT else B91_LONG
        do {
            out.add((bits and BYTE_MASK.toLong()).toByte())
            bits = bits shr BYTE_BITS
            count -= BYTE_BITS
        } while (count > SEVEN_BITS)
        pending = -1
    }
    if (pending >= 0) out.add(((bits or (pending.toLong() shl count)) and BYTE_MASK.toLong()).toByte())
    return out.toByteArray()
}

/** The TELEDIA part in a text payload, or null for anything else. */
@Suppress("ReturnCount")
fun parseTeleDiaPart(payload: ByteString?): TeleDiaPart? {
    if (payload == null || payload.size <= PREFIX_LENGTH + HEADER_LENGTH) return null
    val prefix = payload.substring(0, PREFIX_LENGTH).utf8()
    val body: ByteArray =
        when (prefix) {
            "TB:" -> payload.substring(PREFIX_LENGTH).toByteArray()
            "TD:" -> decodeBase91(payload.substring(PREFIX_LENGTH).utf8()) ?: return null
            else -> return null
        }
    if (body.size <= HEADER_LENGTH) return null
    val id = (body[0].toInt() and BYTE_MASK) or ((body[1].toInt() and BYTE_MASK) shl BYTE_BITS)
    val partByte = body[2].toInt() and BYTE_MASK
    val part = partByte shr NIBBLE_BITS
    val count = (partByte and NIBBLE_MASK) + 1
    if (part >= count) return null
    return TeleDiaPart(id, part, count, body.toByteString(HEADER_LENGTH, body.size - HEADER_LENGTH))
}
