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
package org.meshtastic.feature.node.model

private const val COORDINATE_SCALE = 1_000_000L
private const val COORDINATE_DIGITS = 6
private const val MAX_LATITUDE = 90.0
private const val MAX_LONGITUDE = 180.0
private const val MAX_CHANNEL_INDEX = 7

/**
 * A coordinate with a dot and six decimals whatever the phone's language, which is what the firmware's parser needs.
 */
internal fun formatCoordinate(value: Double): String {
    val scaled = kotlin.math.round(value * COORDINATE_SCALE).toLong()
    val whole = kotlin.math.abs(scaled) / COORDINATE_SCALE
    val fraction = (kotlin.math.abs(scaled) % COORDINATE_SCALE).toString().padStart(COORDINATE_DIGITS, '0')
    return "${if (scaled < 0) "-" else ""}$whole.$fraction"
}

/**
 * `FAKEPOS` for one position packet sent under the node's own id, or null when a value is out of range. Without a
 * [channel] the firmware sends it on the channel the command arrived on, which is the Nexus channel.
 */
fun fakePositionCommand(latitude: Double?, longitude: Double?, altitude: Int?, channel: Int?): String? {
    val valid =
        latitude != null &&
            longitude != null &&
            altitude != null &&
            latitude in -MAX_LATITUDE..MAX_LATITUDE &&
            longitude in -MAX_LONGITUDE..MAX_LONGITUDE &&
            (channel == null || channel in 0..MAX_CHANNEL_INDEX)
    if (!valid) return null
    val base = "FAKEPOS ${formatCoordinate(latitude)} ${formatCoordinate(longitude)} $altitude"
    return if (channel == null) base else "$base C $channel"
}

/** A line of a comparison between two texts. */
data class NexusDiffLine(val kind: Kind, val text: String) {
    enum class Kind {
        SAME,
        REMOVED,
        ADDED,
    }
}

/**
 * A line-by-line comparison of [old] and [new], by longest common subsequence. Fine for dumps of a few hundred lines.
 */
fun diffLines(old: List<String>, new: List<String>): List<NexusDiffLine> {
    val common = Array(old.size + 1) { IntArray(new.size + 1) }
    for (i in old.indices.reversed()) {
        for (j in new.indices.reversed()) {
            common[i][j] = if (old[i] == new[j]) common[i + 1][j + 1] + 1 else maxOf(common[i + 1][j], common[i][j + 1])
        }
    }
    val out = mutableListOf<NexusDiffLine>()
    var i = 0
    var j = 0
    while (i < old.size && j < new.size) {
        when {
            old[i] == new[j] -> {
                out += NexusDiffLine(NexusDiffLine.Kind.SAME, old[i])
                i++
                j++
            }

            common[i + 1][j] >= common[i][j + 1] -> out += NexusDiffLine(NexusDiffLine.Kind.REMOVED, old[i++])

            else -> out += NexusDiffLine(NexusDiffLine.Kind.ADDED, new[j++])
        }
    }
    while (i < old.size) out += NexusDiffLine(NexusDiffLine.Kind.REMOVED, old[i++])
    while (j < new.size) out += NexusDiffLine(NexusDiffLine.Kind.ADDED, new[j++])
    return out
}

/** One switch on which the nodes of a fleet disagree, with who has it on and who has it off. */
data class NexusFleetDifference(val bit: NexusMaskBit, val on: List<String>, val off: List<String>)

/** The switches of [kind] that are not set the same on every node in [readings]. */
fun nexusFleetDifferences(kind: NexusMaskKind, readings: List<NexusMaskReading>): List<NexusFleetDifference> {
    if (readings.size < 2) return emptyList()
    val any = readings.fold(0L) { all, reading -> all or reading.mask }
    return kind.bitsFor(any).mapNotNull { bit ->
        val (on, off) = readings.partition { it.mask.hasBit(bit.bit) }
        NexusFleetDifference(bit, on.map { it.senderName }, off.map { it.senderName }).takeIf {
            on.isNotEmpty() && off.isNotEmpty()
        }
    }
}
