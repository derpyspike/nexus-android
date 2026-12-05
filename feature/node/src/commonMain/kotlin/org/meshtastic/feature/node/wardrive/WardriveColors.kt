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
package org.meshtastic.feature.node.wardrive

import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSource
import org.meshtastic.core.model.wardrive.source

/** Signal strength steps for the coverage colours, strongest first: floor in dBm and ARGB colour. */
internal val RSSI_STEPS: List<Pair<Int, Int>> =
    listOf(
        -80 to 0xFF2E7D32.toInt(),
        -95 to 0xFF9CCC65.toInt(),
        -105 to 0xFFFFB300.toInt(),
        -115 to 0xFFF4511E.toInt(),
        Int.MIN_VALUE to 0xFFC62828.toInt(),
    )

internal const val UNKNOWN_RSSI_COLOR = 0xFF9E9E9E.toInt()

internal fun rssiColor(rssi: Int?): Int =
    if (rssi == null) UNKNOWN_RSSI_COLOR else RSSI_STEPS.first { rssi >= it.first }.second

/** SNR steps for the coverage colours, best first: floor in dB and ARGB colour. */
internal val SNR_STEPS: List<Pair<Float, Int>> =
    listOf(
        5f to 0xFF2E7D32.toInt(),
        0f to 0xFF9CCC65.toInt(),
        -5f to 0xFFFFB300.toInt(),
        -10f to 0xFFF4511E.toInt(),
        Float.NEGATIVE_INFINITY to 0xFFC62828.toInt(),
    )

internal fun snrColor(snr: Float?): Int =
    if (snr == null) UNKNOWN_RSSI_COLOR else SNR_STEPS.first { snr >= it.first }.second

/** Distinct colours for the busiest transmitters when colouring by relay; the rest share [UNKNOWN_RSSI_COLOR]. */
internal val RELAY_PALETTE: List<Int> =
    listOf(
        0xFF1E88E5.toInt(),
        0xFFE53935.toInt(),
        0xFF43A047.toInt(),
        0xFFFB8C00.toInt(),
        0xFF8E24AA.toInt(),
        0xFF00ACC1.toInt(),
        0xFFFDD835.toInt(),
        0xFF6D4C41.toInt(),
        0xFFD81B60.toInt(),
        0xFF3949AB.toInt(),
    )

/** The colour each of the busiest transmitters gets when colouring by relay, in [WardriveSessionView.sources] order. */
internal fun WardriveSessionView.relayColors(): Map<WardriveSource, Int> =
    sources.take(RELAY_PALETTE.size).mapIndexed { index, summary -> summary.source to RELAY_PALETTE[index] }.toMap()

/** The map colour of [packet] under [colorBy]; [relayColors] comes from [relayColors]. */
internal fun pointColor(packet: WardrivePacket, colorBy: WardriveColorBy, relayColors: Map<WardriveSource, Int>): Int =
    when (colorBy) {
        WardriveColorBy.RSSI -> rssiColor(packet.rssi)
        WardriveColorBy.SNR -> snrColor(packet.snr)
        WardriveColorBy.RELAY -> packet.source?.let { relayColors[it] } ?: UNKNOWN_RSSI_COLOR
    }
