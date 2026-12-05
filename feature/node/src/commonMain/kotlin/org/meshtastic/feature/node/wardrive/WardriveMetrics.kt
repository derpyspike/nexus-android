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

/** A reception metric the graphs plot over time. */
enum class WardriveMetric(val unit: String) {
    RSSI("dBm"),
    SNR("dB"),

    /** How the sender heard us, from traceroute replies that came straight back. */
    REMOTE_SNR("dB"),
    FREQUENCY_ERROR("Hz"),
}

/** One plotted reading: when it was heard (epoch millis) and its value. */
data class MetricPoint(val time: Long, val value: Double)

/** The readings of one metric, oldest first, with how many receptions had no reading for it. */
data class MetricSeries(val metric: WardriveMetric, val points: List<MetricPoint>, val missing: Int) {
    val min: Double?
        get() = points.minOfOrNull { it.value }

    val max: Double?
        get() = points.maxOfOrNull { it.value }

    val average: Double?
        get() = if (points.isEmpty()) null else points.sumOf { it.value } / points.size
}

private fun WardrivePacket.valueOf(metric: WardriveMetric): Double? = when (metric) {
    // 0 dBm is what a missing RSSI looks like on some paths; it is not a reading anyone hears in the field.
    WardriveMetric.RSSI -> rssi?.takeIf { it != 0 }?.toDouble()

    WardriveMetric.SNR -> snr?.toDouble()

    WardriveMetric.REMOTE_SNR -> remoteSnr?.toDouble()

    WardriveMetric.FREQUENCY_ERROR -> frequencyError?.toDouble()
}?.takeIf { it.isFinite() }

/** The series of [metric] across [packets], oldest first. Packets without a reading are counted, not plotted. */
fun metricSeries(packets: List<WardrivePacket>, metric: WardriveMetric): MetricSeries {
    val points = packets.mapNotNull { packet -> packet.valueOf(metric)?.let { MetricPoint(packet.time, it) } }
    return MetricSeries(metric, points.sortedBy { it.time }, missing = packets.size - points.size)
}
