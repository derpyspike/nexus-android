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

/** How a position was worked out, so a guess near the receiver can be told apart from a solid fix. */
enum class AdsbFix {
    /** From an even and an odd frame together: needs nothing else. */
    PAIR,

    /** One frame placed near the aircraft's own previous position. */
    TRACK,

    /** One frame placed near the receiving node: right only while the aircraft is within 180 NM of it. */
    RECEIVER,
}

/** An aircraft as heard so far. Every value is the latest one heard; null until a frame carried it. */
data class Aircraft(
    val icao: Int,
    val callsign: String? = null,
    val altitudeFeet: Int? = null,
    val position: AdsbPosition? = null,
    val fix: AdsbFix? = null,
    val positionAt: Long? = null,
    val speedKnots: Double? = null,
    val headingDegrees: Double? = null,
    /** True when [speedKnots] and [headingDegrees] are airspeed and magnetic heading, not ground speed and track. */
    val airspeed: Boolean = false,
    val verticalRateFpm: Int? = null,
    val rssi: Int? = null,
    val frames: Int = 0,
    val lastSeen: Long = 0,
    /** Earlier positions, oldest first, ending with [position]. */
    val track: List<AdsbPosition> = emptyList(),
) {
    /** The ICAO address as aircraft registries write it (`4840D6`). */
    val icaoHex: String
        get() = icao.toString(HEX).uppercase().padStart(ICAO_DIGITS, '0')

    /** The call sign, or the ICAO address before one arrived. */
    val label: String
        get() = callsign?.takeIf { it.isNotBlank() } ?: icaoHex

    private companion object {
        const val HEX = 16
        const val ICAO_DIGITS = 6
    }
}

/** Frames and batches taken in since the app started, and when the last batch arrived. */
data class AdsbStats(val batches: Int = 0, val frames: Int = 0, val rejected: Int = 0, val lastBatchAt: Long? = null)

/**
 * Builds the aircraft list out of OxiMesh ADS-B batches. Not thread-safe: the caller serialises [receive].
 *
 * A position comes from an even and odd frame pair at most [PAIR_MILLIS] apart, else from the aircraft's previous
 * position when that is fresh, else from the receiving node's position. Each fix says which.
 */
class AdsbTracker(private val maxAircraft: Int = MAX_AIRCRAFT, private val trackPoints: Int = TRACK_POINTS) {
    private class State(var aircraft: Aircraft) {
        var even: Pair<AdsbMessage.AirbornePosition, Long>? = null
        var odd: Pair<AdsbMessage.AirbornePosition, Long>? = null
    }

    private val states = linkedMapOf<Int, State>()

    var stats = AdsbStats()
        private set

    /**
     * Takes in one batch that arrived at [receivedAt]. Each frame is dated from its offset: the batch goes out a moment
     * after its last frame. [receiver] is the receiving node's position, for a first fix from one frame.
     */
    fun receive(batch: ByteString, receivedAt: Long, receiver: AdsbPosition?) {
        val entries = AdsbBatch.parse(batch)
        val last = entries.maxOfOrNull { it.offsetMillis } ?: 0
        var rejected = 0
        entries.forEach { entry ->
            val message = ModeS.decode(entry.frame)
            if (message == null) {
                rejected++
            } else {
                apply(message, entry.rssi, receivedAt - (last - entry.offsetMillis), receiver)
            }
        }
        stats =
            stats.copy(
                batches = stats.batches + 1,
                frames = stats.frames + entries.size - rejected,
                rejected = stats.rejected + rejected,
                lastBatchAt = receivedAt,
            )
        trim()
    }

    /** Every aircraft heard within [maxAgeMillis] of [now], latest first. */
    fun aircraft(now: Long, maxAgeMillis: Long = KEEP_MILLIS): List<Aircraft> = states.values
        .map { it.aircraft }
        .filter { now - it.lastSeen <= maxAgeMillis }
        .sortedByDescending { it.lastSeen }

    /** Forgets aircraft not heard within [maxAgeMillis] of [now]. */
    fun prune(now: Long, maxAgeMillis: Long = KEEP_MILLIS) {
        states.values.removeAll { now - it.aircraft.lastSeen > maxAgeMillis }
    }

    fun clear() {
        states.clear()
        stats = AdsbStats()
    }

    private fun apply(message: AdsbMessage, rssi: Int, at: Long, receiver: AdsbPosition?) {
        val state = states.getOrPut(message.icao) { State(Aircraft(message.icao)) }
        val seen = state.aircraft.copy(frames = state.aircraft.frames + 1, lastSeen = at, rssi = rssi)
        state.aircraft =
            when (message) {
                is AdsbMessage.Identification -> seen.copy(callsign = message.callsign.ifBlank { null })

                is AdsbMessage.Velocity ->
                    seen.copy(
                        speedKnots = message.speedKnots ?: seen.speedKnots,
                        headingDegrees = message.headingDegrees ?: seen.headingDegrees,
                        verticalRateFpm = message.verticalRateFpm,
                        airspeed = message.airspeed,
                    )

                is AdsbMessage.AirbornePosition -> located(state, seen, message, at, receiver)

                is AdsbMessage.Other -> seen
            }
    }

    private fun located(
        state: State,
        seen: Aircraft,
        frame: AdsbMessage.AirbornePosition,
        at: Long,
        receiver: AdsbPosition?,
    ): Aircraft {
        if (frame.odd) state.odd = frame to at else state.even = frame to at
        val altitude = frame.altitudeFeet ?: seen.altitudeFeet
        val (position, fix) = fixFor(state, seen, frame, at, receiver) ?: return seen.copy(altitudeFeet = altitude)
        val track = (seen.track + position).takeLast(trackPoints)
        return seen.copy(altitudeFeet = altitude, position = position, fix = fix, positionAt = at, track = track)
    }

    private fun fixFor(
        state: State,
        seen: Aircraft,
        frame: AdsbMessage.AirbornePosition,
        at: Long,
        receiver: AdsbPosition?,
    ): Pair<AdsbPosition, AdsbFix>? {
        val previous = seen.position?.takeIf { at - (seen.positionAt ?: 0) <= TRACK_MILLIS }
        val even = state.even
        val odd = state.odd
        val pair =
            if (even != null && odd != null && kotlin.math.abs(even.second - odd.second) <= PAIR_MILLIS) {
                Cpr.global(even.first, odd.first, evenNewer = !frame.odd)
            } else {
                null
            }
        // A pair needs nothing else, so it wins: it also corrects a track that started from a wrong receiver guess.
        return when {
            pair != null -> pair to AdsbFix.PAIR
            previous != null -> Cpr.local(frame, previous) to AdsbFix.TRACK
            receiver != null -> Cpr.local(frame, receiver) to AdsbFix.RECEIVER
            else -> null
        }
    }

    /** Keeps the [maxAircraft] heard most recently. */
    private fun trim() {
        if (states.size <= maxAircraft) return
        val keep = states.values.sortedByDescending { it.aircraft.lastSeen }.take(maxAircraft).map { it.aircraft.icao }
        states.keys.retainAll(keep.toSet())
    }

    companion object {
        /** Frames of one pair must be this close together for a global decode. */
        const val PAIR_MILLIS = 10_000L

        /** A previous position this fresh is close enough to place one frame against. */
        const val TRACK_MILLIS = 60_000L

        /** How long an aircraft stays listed without a frame. */
        const val KEEP_MILLIS = 5 * 60_000L

        const val MAX_AIRCRAFT = 300
        const val TRACK_POINTS = 120
    }
}
