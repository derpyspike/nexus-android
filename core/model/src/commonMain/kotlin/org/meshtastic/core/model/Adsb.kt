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

import okio.ByteString
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

/** One aircraft frame from an OxiMesh ADS-B batch, [offsetMillis] after the batch's first frame. */
data class AdsbEntry(val offsetMillis: Int, val rssi: Int, val frame: ByteString)

/**
 * OxiMesh's ADS-B batch, JRAW type 3 (`crates/oximesh-node/src/adsb.rs`): up to 14 entries of 17 bytes, each a u16
 * little-endian ms offset since the batch's first frame, the RSSI as an i8 in dBm, and the whole 14-byte Mode S frame
 * with its parity bytes put back.
 */
object AdsbBatch {
    const val FRAME_LEN = 14
    const val ENTRY_LEN = 2 + 1 + FRAME_LEN

    /** The batch's entries; a cut-off entry at the end is left out. */
    fun parse(batch: ByteString): List<AdsbEntry> = (0 until batch.size / ENTRY_LEN).map { index ->
        val at = index * ENTRY_LEN
        val offset = (batch[at].toInt() and 0xFF) or ((batch[at + 1].toInt() and 0xFF) shl 8)
        AdsbEntry(offset, batch[at + 2].toInt(), batch.substring(at + 3, at + ENTRY_LEN))
    }
}

/** A latitude and longitude in degrees. */
data class AdsbPosition(val latitude: Double, val longitude: Double)

/** What one extended squitter says. Every kind carries the aircraft's 24-bit ICAO address. */
sealed interface AdsbMessage {
    val icao: Int

    /** Type codes 1-4: the call sign (`KLM1023`) and the emitter category. */
    data class Identification(override val icao: Int, val callsign: String, val category: Int) : AdsbMessage

    /**
     * Type codes 9-18 and 20-22: an airborne position as a CPR pair. [altitudeFeet] is barometric (type 9-18, 25 ft
     * steps) and null for the rarer 100 ft Gillham coding and for GNSS heights (type 20-22).
     */
    data class AirbornePosition(
        override val icao: Int,
        val altitudeFeet: Int?,
        val odd: Boolean,
        val latCpr: Int,
        val lonCpr: Int,
    ) : AdsbMessage

    /**
     * Type code 19: ground speed and track (subtypes 1, 2), or airspeed and magnetic heading (3, 4) when [airspeed].
     * Each value is null when the aircraft marked it unavailable.
     */
    data class Velocity(
        override val icao: Int,
        val speedKnots: Double?,
        val headingDegrees: Double?,
        val verticalRateFpm: Int?,
        val airspeed: Boolean,
    ) : AdsbMessage

    /** Any other type code (surface positions, status, operational status...): it still proves the aircraft is near. */
    data class Other(override val icao: Int, val typeCode: Int) : AdsbMessage
}

/**
 * Decodes Mode S extended squitters (DF17, and DF18 with CF 0, the ones with a real ICAO address). Bit positions follow
 * "The 1090 Megahertz Riddle" (Junzi Sun), counting the 56-bit ME field from 1.
 */
object ModeS {
    private const val GENERATOR = 0x1FFF409
    private const val CALLSIGN_CHARS = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ##### ###############0123456789######"

    /** The CRC-24 of [data]: the parity bytes for the first 11, zero over a whole valid frame. */
    fun parity(data: ByteString): Int {
        var crc = 0
        for (i in 0 until data.size) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 16)
            repeat(8) {
                crc = crc shl 1
                if ((crc and 0x1000000) != 0) crc = crc xor GENERATOR
            }
        }
        return crc and 0xFFFFFF
    }

    /** The message in [frame], or null for another downlink format, a TIS-B relay or a frame that fails its parity. */
    fun decode(frame: ByteString): AdsbMessage? {
        val format = (frame.getOrZero(0) shr 3) and 0x1F
        val realAddress = format == 17 || (format == 18 && (frame.getOrZero(0) and 0x07) == 0)
        if (frame.size != AdsbBatch.FRAME_LEN || !realAddress || parity(frame) != 0) return null
        val icao = (frame.getOrZero(1) shl 16) or (frame.getOrZero(2) shl 8) or frame.getOrZero(3)
        val me = (4..10).fold(0L) { acc, i -> (acc shl 8) or frame.getOrZero(i).toLong() }
        return when (val typeCode = bits(me, 1, 5)) {
            in 1..4 -> identification(icao, me)

            in 9..18,
            in 20..22,
            -> position(icao, me, barometric = typeCode <= 18)

            19 -> velocity(icao, me)

            else -> AdsbMessage.Other(icao, typeCode)
        }
    }

    private fun ByteString.getOrZero(index: Int): Int = if (index < size) this[index].toInt() and 0xFF else 0

    /** [length] bits of the ME field from bit [start], counting from 1 at the most significant. */
    internal fun bits(me: Long, start: Int, length: Int): Int =
        ((me ushr (56 - (start - 1) - length)) and ((1L shl length) - 1)).toInt()

    private fun identification(icao: Int, me: Long): AdsbMessage {
        val text = (0 until 8).map { CALLSIGN_CHARS[bits(me, 9 + 6 * it, 6)] }.joinToString("")
        return AdsbMessage.Identification(icao, text.replace("#", "").trim(), bits(me, 6, 3))
    }

    private fun position(icao: Int, me: Long, barometric: Boolean) = AdsbMessage.AirbornePosition(
        icao = icao,
        altitudeFeet = if (barometric) altitude(bits(me, 9, 12)) else null,
        odd = bits(me, 22, 1) == 1,
        latCpr = bits(me, 23, 17),
        lonCpr = bits(me, 40, 17),
    )

    /** The 12-bit altitude code in 25 ft steps (Q bit set); null for Gillham coding or "no altitude". */
    private fun altitude(code: Int): Int? {
        if (code == 0 || (code and 0x10) == 0) return null
        val steps = ((code and 0xFE0) shr 1) or (code and 0x0F)
        return steps * 25 - 1000
    }

    private fun velocity(icao: Int, me: Long): AdsbMessage {
        val subtype = bits(me, 6, 3)
        val rate = bits(me, 38, 9).takeIf { it != 0 }?.let { (it - 1) * 64 * sign(bits(me, 37, 1)) }
        return when (subtype) {
            1,
            2,
            -> groundVelocity(icao, me, if (subtype == 2) 4 else 1, rate)

            3,
            4,
            -> airVelocity(icao, me, if (subtype == 4) 4 else 1, rate)

            else -> AdsbMessage.Other(icao, 19)
        }
    }

    private fun groundVelocity(icao: Int, me: Long, scale: Int, rate: Int?): AdsbMessage {
        val eastWest = bits(me, 15, 10)
        val northSouth = bits(me, 26, 10)
        if (eastWest == 0 || northSouth == 0) return AdsbMessage.Velocity(icao, null, null, rate, airspeed = false)
        val east = ((eastWest - 1) * scale * sign(bits(me, 14, 1))).toDouble()
        val north = ((northSouth - 1) * scale * sign(bits(me, 25, 1))).toDouble()
        val track = (atan2(east, north) * 180 / PI).mod(360.0)
        return AdsbMessage.Velocity(icao, hypot(east, north), track, rate, airspeed = false)
    }

    private fun airVelocity(icao: Int, me: Long, scale: Int, rate: Int?): AdsbMessage {
        val heading = if (bits(me, 14, 1) == 1) bits(me, 15, 10) * 360.0 / 1024 else null
        val speed = bits(me, 26, 10).takeIf { it != 0 }?.let { ((it - 1) * scale).toDouble() }
        return AdsbMessage.Velocity(icao, speed, heading, rate, airspeed = true)
    }

    private fun sign(bit: Int) = if (bit == 1) -1 else 1
}

/**
 * Compact Position Reporting for airborne positions: a position needs an even and an odd frame together ([global]), or
 * one frame and a reference within 180 NM ([local]).
 */
object Cpr {
    private const val ZONES = 15
    private const val SCALE = 131072.0

    /** The number of longitude zones at [latitude]. */
    fun longitudeZones(latitude: Double): Int {
        val lat = abs(latitude)
        return when {
            lat == 0.0 -> 59

            lat == 87.0 -> 2

            lat > 87.0 -> 1

            else -> {
                val a = 1 - cos(PI / (2 * ZONES))
                val b = cos(PI / 180 * lat).let { it * it }
                floor(2 * PI / acos(1 - a / b)).toInt()
            }
        }
    }

    /**
     * The position from an [even] and an [odd] frame (sent at most 10 s apart), at the newer one's place; null when
     * they straddle a longitude zone boundary.
     */
    fun global(
        even: AdsbMessage.AirbornePosition,
        odd: AdsbMessage.AirbornePosition,
        evenNewer: Boolean,
    ): AdsbPosition? {
        val latEven = even.latCpr / SCALE
        val latOdd = odd.latCpr / SCALE
        val j = floor(59 * latEven - 60 * latOdd + 0.5)
        val evenLat = wrapLatitude(360.0 / 60 * (j.mod(60.0) + latEven))
        val oddLat = wrapLatitude(360.0 / 59 * (j.mod(59.0) + latOdd))
        val zones = longitudeZones(evenLat)
        if (zones != longitudeZones(oddLat)) return null
        val lonEven = even.lonCpr / SCALE
        val lonOdd = odd.lonCpr / SCALE
        val m = floor(lonEven * (zones - 1) - lonOdd * zones + 0.5)
        val lat = if (evenNewer) evenLat else oddLat
        val n = max(if (evenNewer) zones else zones - 1, 1)
        val lon = 360.0 / n * (m.mod(n.toDouble()) + if (evenNewer) lonEven else lonOdd)
        return AdsbPosition(lat, wrapLongitude(lon))
    }

    /** The position of one frame nearest [reference], which must be within 180 NM of the aircraft. */
    fun local(frame: AdsbMessage.AirbornePosition, reference: AdsbPosition): AdsbPosition {
        val i = if (frame.odd) 1 else 0
        val latCpr = frame.latCpr / SCALE
        val lonCpr = frame.lonCpr / SCALE
        val dLat = 360.0 / (60 - i)
        val j = floor(reference.latitude / dLat) + floor(reference.latitude.mod(dLat) / dLat - latCpr + 0.5)
        val lat = dLat * (j + latCpr)
        val dLon = 360.0 / max(longitudeZones(lat) - i, 1)
        val m = floor(reference.longitude / dLon) + floor(reference.longitude.mod(dLon) / dLon - lonCpr + 0.5)
        return AdsbPosition(lat, wrapLongitude(dLon * (m + lonCpr)))
    }

    private fun wrapLatitude(lat: Double) = if (lat >= 270) lat - 360 else lat

    private fun wrapLongitude(lon: Double) = if (lon >= 180) lon - 360 else lon
}
