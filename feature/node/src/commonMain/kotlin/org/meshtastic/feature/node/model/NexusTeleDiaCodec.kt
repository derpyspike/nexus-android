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
@file:Suppress("MagicNumber") // Bit widths and masks of the firmware's wire format.

package org.meshtastic.feature.node.model

/** One sample: minutes after local midnight and the raw value in the series' own unit. */
data class NexusTeleDiaSample(val minute: Int, val value: Int)

/**
 * One day of a TELEDIA message. [dayNumber] counts local days since 1970-01-01, [utcOffsetMinutes] is local time minus
 * UTC, [flags] bit 0 means the temperature came from an I2C sensor and bit 1 from the chip.
 */
data class NexusTeleDiaDay(
    val dayNumber: Int,
    val utcOffsetMinutes: Int,
    val flags: Int,
    val series: Map<NexusTeleDiaSeries, List<NexusTeleDiaSample>>,
)

/** Codec versions the decoder reads: 4 (fixed Rice k), 5 (adaptive k), 6 (twelve series). */
private const val MIN_VERSION = 4
private const val MAX_VERSION = 6
private const val OLD_SERIES = 5
private const val MIN_PER_DAY = 1440
private const val RICE_ESCAPE = 24
private const val ADAPTIVE_MAX_K = 24
private const val ADAPTIVE_CAP = 0xFFFFL
private val ADAPTIVE_RESET = intArrayOf(4, 8, 16, 32)

/** LSB-first bit reader over the message without its CRC. Reading past the end clears [ok] and returns ones. */
private class BitReader(private val bytes: ByteArray, private val length: Int) {
    var ok = true
        private set

    private var pos = 0
    private var acc = 0
    private var bitsLeft = 0

    fun bit(): Int {
        if (bitsLeft == 0) {
            if (pos >= length) {
                ok = false
                return 1
            }
            acc = bytes[pos++].toInt() and 0xFF
            bitsLeft = 8
        }
        val b = acc and 1
        acc = acc ushr 1
        bitsLeft--
        return b
    }

    /** Up to 32 bits as an unsigned value in a Long. */
    fun bits(n: Int): Long {
        var v = 0L
        for (i in 0 until n) v = v or (bit().toLong() shl i)
        return v
    }

    /** LEB128 in 8-bit groups; null (and not ok) past 35 bits. */
    fun varint(): Long {
        var v = 0L
        var shift = 0
        while (shift < 35 && ok) {
            val c = bits(8)
            v = v or ((c and 0x7F) shl shift)
            if (c and 0x80 == 0L) return v and 0xFFFFFFFFL
            shift += 7
        }
        ok = false
        return 0
    }

    fun rice(k: Int): Long {
        var q = 0L
        while (ok && bit() == 0) {
            if (++q == RICE_ESCAPE.toLong()) return bits(32)
        }
        return ((q shl k) or bits(k)) and 0xFFFFFFFFL
    }
}

/** LOCO-I adaptive Rice parameter, as the firmware's `Ada`. */
private class AdaptiveK(k0: Int, resetIndex: Int) {
    private var a = 1L shl k0
    private var n = 1L
    private val reset = ADAPTIVE_RESET[resetIndex].toLong()

    fun k(): Int {
        var k = 0
        while ((n shl k) < a && k < ADAPTIVE_MAX_K) k++
        return k
    }

    fun add(z: Long) {
        a += if (z > ADAPTIVE_CAP) ADAPTIVE_CAP else z
        if (++n >= reset) {
            a = (a + 1) shr 1
            n = (n + 1) shr 1
        }
    }
}

private fun unzigzag(v: Long): Int = ((v ushr 1) xor -(v and 1)).toInt()

private fun floorDiv(a: Long, b: Long): Long {
    var q = a / b
    if (a % b != 0L && ((a < 0) != (b < 0))) q--
    return q
}

private fun clamp32(p: Long): Int = when {
    p > Int.MAX_VALUE -> Int.MAX_VALUE
    p < Int.MIN_VALUE + 1L -> Int.MIN_VALUE + 1
    else -> p.toInt()
}

/** 0 previous value, 1 line through the last two, 2 mean of the last three, 3 mean of the last two. */
private fun predict(predictor: Int, v: IntArray, i: Int): Int = when {
    predictor == 1 && i >= 2 -> clamp32(2L * v[i - 1] - v[i - 2])
    predictor == 2 && i >= 3 -> clamp32(floorDiv(v[i - 1].toLong() + v[i - 2] + v[i - 3] + 1, 3))
    predictor == 3 && i >= 2 -> clamp32(floorDiv(v[i - 1].toLong() + v[i - 2] + 1, 2))
    else -> v[i - 1]
}

/** CRC-16/CCITT-FALSE. */
internal fun nexusTeleDiaCrc16(bytes: ByteArray, length: Int = bytes.size): Int {
    var c = 0xFFFF
    for (i in 0 until length) {
        c = c xor ((bytes[i].toInt() and 0xFF) shl 8)
        repeat(8) { c = if (c and 0x8000 != 0) ((c shl 1) xor 0x1021) and 0xFFFF else (c shl 1) and 0xFFFF }
    }
    return c
}

/** The minutes of one series' samples: every slot from the first to the last, minus the runs of missing slots. */
@Suppress("ReturnCount")
private fun readMinutes(r: BitReader, interval: Int, mode: Int): IntArray? {
    var firstMinute = 0L
    var lastSlot = ((MIN_PER_DAY - 1) / interval).toLong()
    if (mode and 16 == 0) {
        firstMinute = r.varint()
        lastSlot = r.varint()
    }
    if (firstMinute >= MIN_PER_DAY || firstMinute + lastSlot * interval >= MIN_PER_DAY) return null
    val runs = if (mode and 4 != 0) r.varint() else 0L
    val minutes = ArrayList<Int>()
    var slot = 0L
    var done = 0L
    var nextAt = if (runs > 0) r.varint() else Long.MAX_VALUE
    var runLength = if (runs > 0) r.varint() else 0L
    minutes.add(firstMinute.toInt())
    while (r.ok) {
        slot++
        if (minutes.size.toLong() == nextAt) {
            slot += runLength
            if (++done < runs) {
                nextAt += r.varint()
                runLength = r.varint()
            } else {
                nextAt = Long.MAX_VALUE
            }
        }
        if (slot > lastSlot) break
        minutes.add((firstMinute + slot * interval).toInt())
    }
    return minutes.toIntArray()
}

@Suppress("ReturnCount")
private fun readSeries(r: BitReader, version: Int): List<NexusTeleDiaSample>? {
    val interval = r.varint()
    val mode = r.bits(8).toInt()
    if (interval < 1 || interval > MIN_PER_DAY) return null
    val predictor = mode and 3
    val k = mode ushr 5
    val adaptive = version >= 5 && r.bit() == 1
    val resetIndex = if (adaptive) r.bits(2).toInt() else 0
    val minutes = readMinutes(r, interval.toInt(), mode) ?: return null
    val first = unzigzag(r.varint())
    val step = if (mode and 8 != 0) r.varint() else 1L
    val values = IntArray(minutes.size)
    val ada = AdaptiveK(k, resetIndex)
    for (i in 1 until minutes.size) {
        if (!r.ok) break
        val z = r.rice(if (adaptive) ada.k() else k)
        ada.add(z)
        values[i] = predict(predictor, values, i) + unzigzag(z)
    }
    return minutes.indices.map { NexusTeleDiaSample(minutes[it], (first + values[it].toLong() * step).toInt()) }
}

/**
 * The days in a whole TELEDIA message (the parts joined), or null when the CRC does not match, the version is unknown
 * or the bits run out. A port of `codec::decode` in the firmware's `NexusTeleDiaCodec.cpp`.
 */
@Suppress("ReturnCount")
fun decodeNexusTeleDia(message: ByteArray): List<NexusTeleDiaDay>? {
    val length = message.size
    if (length < 4) return null
    val stored = (message[length - 2].toInt() and 0xFF) or ((message[length - 1].toInt() and 0xFF) shl 8)
    if (nexusTeleDiaCrc16(message, length - 2) != stored) return null
    val r = BitReader(message, length - 2)
    val version = r.bits(4).toInt()
    if (version !in MIN_VERSION..MAX_VERSION) return null
    val presentBits = if (version >= MAX_VERSION) NexusTeleDiaSeries.entries.size else OLD_SERIES
    val dayCount = r.bits(4).toInt()
    val days = ArrayList<NexusTeleDiaDay>(dayCount)
    repeat(dayCount) {
        if (!r.ok) return null
        val dayNumber = r.bits(16).toInt()
        val offset = r.bits(8).toInt().toByte() * 15
        val present = r.bits(presentBits).toInt()
        val flags = r.bits(2).toInt()
        val series = LinkedHashMap<NexusTeleDiaSeries, List<NexusTeleDiaSample>>()
        NexusTeleDiaSeries.entries.forEachIndexed { index, kind ->
            if (present and (1 shl index) != 0 && r.ok) series[kind] = readSeries(r, version) ?: return null
        }
        days.add(NexusTeleDiaDay(dayNumber, offset, flags, series))
    }
    return days.takeIf { r.ok }
}
