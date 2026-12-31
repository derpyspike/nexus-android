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
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import org.meshtastic.proto.PortNum

/**
 * A voice message, one mesh packet: FocalCodec codes at 25 per second and 13 bits each (0.33 kbit/s).
 *
 * On the air it is a [PORT] payload: `J` `V`, a format byte, a part byte (index in the high four bits, count in the low
 * four), then the codes packed most significant bit first. The app stores and queues it as a text message holding the
 * same bytes in base64 ([toText]), so history, delivery status and resending work as for any message; the packet is
 * turned to and from the wire form at the radio boundary. Every packet plays on its own, so a lost one never spoils the
 * others.
 */
data class VoiceNote(val codes: List<Int>, val part: Int = 0, val partCount: Int = 1) {
    init {
        require(partCount in 1..MAX_PARTS && part in 0 until partCount) { "Voice part $part of $partCount" }
        require(codes.size in 1..MAX_CODES) { "A voice note holds 1 to $MAX_CODES codes" }
        require(codes.all { it in 0 until CODEBOOK_SIZE }) { "Voice code out of range" }
    }

    val durationMillis: Int
        get() = codes.size * CODE_MILLIS

    /** What the conversation list, notifications and quotes show in place of the encoded text. */
    val label: String
        get() {
            val seconds = ((durationMillis + MILLIS_PER_SECOND / 2) / MILLIS_PER_SECOND).coerceAtLeast(1)
            val position = if (partCount > 1) " (${part + 1}/$partCount)" else ""
            return "🎤 0:${seconds.toString().padStart(2, '0')}$position"
        }

    fun toWire(): ByteString {
        val out = ByteArray(HEADER_SIZE + (codes.size * CODE_BITS + BYTE_BITS - 1) / BYTE_BITS)
        MAGIC.copyInto(out)
        out[MAGIC.size] = (part shl PART_BITS or partCount).toByte()
        codes.forEachIndexed { index, code ->
            for (bit in 0 until CODE_BITS) {
                if (code shr (CODE_BITS - 1 - bit) and 1 == 1) {
                    val at = index * CODE_BITS + bit
                    val byte = HEADER_SIZE + at / BYTE_BITS
                    out[byte] = (out[byte].toInt() or (TOP_BIT shr at % BYTE_BITS)).toByte()
                }
            }
        }
        return out.toByteString()
    }

    fun toText(): String = TEXT_PREFIX + toWire().base64()

    companion object {
        const val SAMPLE_RATE = 16_000
        const val SAMPLES_PER_CODE = 640

        /**
         * A core port, because nodes set to CORE_PORTNUMS_ONLY neither relay the private one nor, some of them, hand it
         * to the phone. The payload is binary, which the plain text port would show as garbage in other apps.
         */
        val PORT = PortNum.TEXT_MESSAGE_COMPRESSED_APP

        /** Fills a 200-byte payload, the size the app allows a text message: 4.8 s, the longest recording. */
        const val MAX_CODES = 120
        const val MAX_SAMPLES = MAX_CODES * SAMPLES_PER_CODE

        /** A recording is sent as one packet, but the format numbers up to four, which are shown as they come. */
        const val MAX_PARTS = 4

        private const val CODE_BITS = 13
        private const val CODEBOOK_SIZE = 1 shl CODE_BITS
        private const val CODE_MILLIS = 40
        private const val MILLIS_PER_SECOND = 1_000
        private const val BYTE_BITS = 8
        private const val TOP_BIT = 0x80
        private const val TEXT_PREFIX = "🎤jv1:"
        private const val FORMAT_FOCAL_25HZ: Byte = 2
        private val MAGIC = byteArrayOf('J'.code.toByte(), 'V'.code.toByte(), FORMAT_FOCAL_25HZ)

        private const val HEADER_SIZE = 4
        private const val PART_BITS = 4
        private const val PART_MASK = 0xF

        /** The voice note in a [PORT] payload, or null when the payload is something else. */
        @Suppress("ReturnCount")
        fun fromWire(payload: ByteString): VoiceNote? {
            val isVoice = payload.size > HEADER_SIZE && MAGIC.indices.all { payload[it] == MAGIC[it] }
            // The padding is always shorter than a code, so the length alone gives the count.
            val count = (payload.size - HEADER_SIZE) * BYTE_BITS / CODE_BITS
            if (!isVoice || count !in 1..MAX_CODES) return null
            val part = payload[MAGIC.size].toInt() shr PART_BITS and PART_MASK
            val partCount = payload[MAGIC.size].toInt() and PART_MASK
            if (partCount !in 1..MAX_PARTS || part >= partCount) return null
            return VoiceNote(
                part = part,
                partCount = partCount,
                codes =
                List(count) { index ->
                    (0 until CODE_BITS).fold(0) { code, bit ->
                        val at = index * CODE_BITS + bit
                        val byte = payload[HEADER_SIZE + at / BYTE_BITS].toInt()
                        code shl 1 or (byte shr (BYTE_BITS - 1 - at % BYTE_BITS) and 1)
                    }
                },
            )
        }

        fun fromText(text: String?): VoiceNote? =
            text?.takeIf { it.startsWith(TEXT_PREFIX) }?.removePrefix(TEXT_PREFIX)?.decodeBase64()?.let(::fromWire)
    }
}

/** [text] as a person should read it: a voice note's [VoiceNote.label], anything else unchanged. */
fun readableMessageText(text: String): String = VoiceNote.fromText(text)?.label ?: text
