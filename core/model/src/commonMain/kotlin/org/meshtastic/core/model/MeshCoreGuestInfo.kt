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
@file:Suppress("MagicNumber")

package org.meshtastic.core.model

import okio.Buffer
import okio.ByteString

/*
 * Answers a repeater or room server gives any signed-in client, guests included. Each RESPONSE starts with the 4-byte
 * tag of the request it answers; the readers here take the whole response and skip it.
 */

private const val TAG_SIZE = 4

/** The answer to [MeshCoreRequest.GET_OWNER_INFO]: `"<firmware>\n<name>\n<owner>"`. */
data class MeshCoreOwnerInfo(val firmwareVersion: String, val nodeName: String, val owner: String) {
    companion object {
        /** Null when the answer has no text at all. The owner text may itself hold line breaks, so it keeps them. */
        fun read(response: ByteString): MeshCoreOwnerInfo? {
            val text = response.trimmedText(TAG_SIZE) ?: return null
            val parts = text.split('\n', limit = 3)
            return MeshCoreOwnerInfo(
                firmwareVersion = parts[0].trim(),
                nodeName = parts.getOrElse(1) { "" }.trim(),
                owner = parts.getOrElse(2) { "" }.trim(),
            )
        }
    }
}

/** Neighbours request: version 0, ordered newest heard first, with 6-byte key prefixes. */
object MeshCoreNeighbourRequest {
    const val PREFIX_SIZE = 6

    /** As many entries as fit the repeater's 130-byte answer buffer at 11 bytes each. */
    const val PAGE_SIZE = 11
    private const val ORDER_NEWEST_FIRST = 0

    /** The bytes after the request type: version, count, offset (LE16), order, key prefix length. */
    fun extra(offset: Int = 0): ByteArray = byteArrayOf(
        0,
        PAGE_SIZE.toByte(),
        offset.toByte(),
        (offset shr 8).toByte(),
        ORDER_NEWEST_FIRST.toByte(),
        PREFIX_SIZE.toByte(),
    )
}

/** One node a repeater hears directly. */
data class MeshCoreNeighbour(
    /** The first [MeshCoreNeighbourRequest.PREFIX_SIZE] bytes of its public key. */
    val keyPrefix: ByteString,
    val heardSecondsAgo: Long,
    /** SNR the repeater heard it with, in dB. */
    val snr: Float,
)

/** The answer to [MeshCoreRequest.GET_NEIGHBOURS]: one page of [neighbours] out of [total]. */
data class MeshCoreNeighbours(val total: Int, val neighbours: List<MeshCoreNeighbour>) {
    companion object {
        private const val SNR_SCALE = 4f
        private const val ENTRY_TAIL = 5

        /** Null when the answer is too short for its own counts. */
        @Suppress("ReturnCount")
        fun read(response: ByteString, prefixSize: Int = MeshCoreNeighbourRequest.PREFIX_SIZE): MeshCoreNeighbours? {
            if (response.size < TAG_SIZE + 4) return null
            val b = Buffer().write(response.substring(TAG_SIZE))
            val total = b.readShortLe().toInt() and 0xFFFF
            val count = b.readShortLe().toInt() and 0xFFFF
            if (b.size < count.toLong() * (prefixSize + ENTRY_TAIL)) return null
            val list =
                List(count) {
                    MeshCoreNeighbour(
                        keyPrefix = b.readByteString(prefixSize.toLong()),
                        heardSecondsAgo = b.readIntLe().toLong() and 0xFFFFFFFFL,
                        snr = b.readByte() / SNR_SCALE,
                    )
                }
            return MeshCoreNeighbours(total, list)
        }
    }
}

/** What a Cayenne LPP reading measures, with its size on the wire and its scale. */
enum class LppKind(val code: Int, val size: Int, val divisor: Double, val signed: Boolean, val unit: String) {
    DIGITAL_INPUT(0, 1, 1.0, false, ""),
    DIGITAL_OUTPUT(1, 1, 1.0, false, ""),
    ANALOG_INPUT(2, 2, 100.0, true, ""),
    ANALOG_OUTPUT(3, 2, 100.0, true, ""),
    GENERIC_SENSOR(100, 4, 1.0, false, ""),
    LUMINOSITY(101, 2, 1.0, false, "lx"),
    PRESENCE(102, 1, 1.0, false, ""),
    TEMPERATURE(103, 2, 10.0, true, "°C"),
    HUMIDITY(104, 1, 2.0, false, "%"),
    BAROMETER(115, 2, 10.0, false, "hPa"),
    VOLTAGE(116, 2, 100.0, true, "V"),
    CURRENT(117, 2, 1000.0, true, "A"),
    FREQUENCY(118, 4, 1.0, false, "Hz"),
    PERCENTAGE(120, 1, 1.0, false, "%"),
    ALTITUDE(121, 2, 1.0, true, "m"),
    CONCENTRATION(125, 2, 1.0, false, "ppm"),
    POWER(128, 2, 1.0, false, "W"),
    DISTANCE(130, 4, 1000.0, false, "m"),
    ENERGY(131, 4, 1000.0, false, "kWh"),
    DIRECTION(132, 2, 1.0, false, "°"),
    UNIX_TIME(133, 4, 1.0, false, ""),
    SWITCH(142, 1, 1.0, false, ""),
    ;

    companion object {
        fun of(code: Int): LppKind? = entries.firstOrNull { it.code == code }
    }
}

/** One telemetry value; [kind] is null for a GPS fix, which carries [latitude], [longitude] and [value] as altitude. */
data class MeshCoreTelemetryReading(
    val channel: Int,
    val kind: LppKind?,
    val value: Double,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

/**
 * The answer to [MeshCoreRequest.GET_TELEMETRY]: Cayenne LPP, big-endian `[channel][type][value]` records. Channel 1 is
 * the node itself. A guest only gets the base readings (battery, chip temperature). [unreadable] is true when an
 * unknown type stopped the reading early, so the list may be missing values that followed it.
 */
data class MeshCoreTelemetry(val readings: List<MeshCoreTelemetryReading>, val unreadable: Boolean) {
    companion object {
        private const val LPP_GPS = 136
        private const val GPS_SIZE = 9
        private const val GPS_DEGREE_DIVISOR = 10_000.0
        private const val GPS_ALTITUDE_DIVISOR = 100.0

        fun read(response: ByteString): MeshCoreTelemetry {
            val data = if (response.size > TAG_SIZE) response.substring(TAG_SIZE) else ByteString.EMPTY
            val readings = mutableListOf<MeshCoreTelemetryReading>()
            var at = 0
            var unreadable = false
            // MeshCore pads the plaintext with zeros; channel 0 is never used, so it marks the end.
            while (at + 2 <= data.size && data[at].toInt() != 0) {
                val channel = data[at].toInt() and 0xFF
                val type = data[at + 1].toInt() and 0xFF
                val reading = readOne(data, at + 2, channel, type)
                if (reading == null) {
                    unreadable = true
                    break
                }
                readings += reading.first
                at += 2 + reading.second
            }
            return MeshCoreTelemetry(readings, unreadable)
        }

        @Suppress("ReturnCount")
        private fun readOne(data: ByteString, at: Int, channel: Int, type: Int): Pair<MeshCoreTelemetryReading, Int>? {
            if (type == LPP_GPS) {
                if (at + GPS_SIZE > data.size) return null
                val reading =
                    MeshCoreTelemetryReading(
                        channel = channel,
                        kind = null,
                        value = bigEndian(data, at + 6, 3, true) / GPS_ALTITUDE_DIVISOR,
                        latitude = bigEndian(data, at, 3, true) / GPS_DEGREE_DIVISOR,
                        longitude = bigEndian(data, at + 3, 3, true) / GPS_DEGREE_DIVISOR,
                    )
                return reading to GPS_SIZE
            }
            val kind = LppKind.of(type) ?: return null
            if (at + kind.size > data.size) return null
            val raw = bigEndian(data, at, kind.size, kind.signed)
            return MeshCoreTelemetryReading(channel, kind, raw / kind.divisor) to kind.size
        }

        private fun bigEndian(data: ByteString, at: Int, size: Int, signed: Boolean): Long {
            var v = 0L
            for (i in 0 until size) v = (v shl 8) or (data[at + i].toLong() and 0xFF)
            val bits = size * 8
            return if (signed && bits < 64 && v and (1L shl (bits - 1)) != 0L) v - (1L shl bits) else v
        }
    }
}

/** Text after [from] up to the first zero byte, or null when there is none. */
private fun ByteString.trimmedText(from: Int): String? {
    if (size <= from) return null
    var end = from
    while (end < size && this[end].toInt() != 0) end++
    return substring(from, end).utf8().takeIf { it.isNotBlank() }
}
