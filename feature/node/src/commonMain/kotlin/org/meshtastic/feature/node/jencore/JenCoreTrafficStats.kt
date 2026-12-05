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
package org.meshtastic.feature.node.jencore

/** One bar of a breakdown: what was counted and how often. */
data class Counted<T>(val key: T, val count: Int)

/** Traffic figures over a list of packets. Every list is sorted with the largest count first unless noted. */
data class JenCoreTrafficStats(
    val total: Int,
    /** Receive time of the oldest and newest packet; null when there are none. */
    val oldest: Long?,
    val newest: Long?,
    /** Packets per hour between [oldest] and [newest]; null when they are less than a minute apart. */
    val perHour: Double?,
    val bySource: List<Counted<PacketSource>>,
    val byType: List<Counted<Int>>,
    val byRoute: List<Counted<Int>>,
    /** Sorted by hash size, not by count. */
    val byHashSize: List<Counted<Int>>,
    /** Repeaters a flood packet passed, 0 to [MAX_HOP_BUCKET] where the last bucket means "that many or more". */
    val byHops: List<Counted<Int>>,
    /** Raw `rx_sf_tier` bytes. */
    val bySfTier: List<Counted<Int>>,
    /** Hash (hex) of the repeater a flood packet was heard from. */
    val topRepeaters: List<Counted<String>>,
    /** Names from decoded channel messages and adverts. */
    val topSenders: List<Counted<String>>,
    /** Channel messages per channel: its name when the app could read it, otherwise `0x` and the channel hash. */
    val byChannel: List<Counted<String>>,
    val groupTexts: Int,
    val groupTextsDecoded: Int,
    val averageRssi: Double?,
    val averageSnr: Double?,
    /** Packets in each of the last [ACTIVITY_HOURS] hours before `now`, oldest hour first. */
    val activity: List<Int>,
)

private fun <T> Iterable<T>.counted(limit: Int = Int.MAX_VALUE): List<Counted<T>> = groupingBy {
    it
}
    .eachCount()
    .map { (key, count) -> Counted(key, count) }
    .sortedByDescending { it.count }
    .take(limit)

/** Figures for these packets. [now] anchors the hourly activity, in epoch millis. */
fun List<JenCorePacketRow>.trafficStats(now: Long): JenCoreTrafficStats {
    val oldest = minOfOrNull { it.time }
    val newest = maxOfOrNull { it.time }
    val span = if (oldest != null && newest != null) newest - oldest else 0L
    val flood = filter { it.isFlood }
    val groupTexts = filter { it.payloadType == PAYLOAD_GRP_TXT }
    val rssi = mapNotNull { it.rssi }
    val snr = mapNotNull { it.snr }
    val activity = IntArray(ACTIVITY_HOURS)
    forEach { row ->
        val hoursAgo = (now - row.time) / MILLIS_PER_HOUR
        if (row.time <= now && hoursAgo < ACTIVITY_HOURS) activity[ACTIVITY_HOURS - 1 - hoursAgo.toInt()]++
    }
    return JenCoreTrafficStats(
        total = size,
        oldest = oldest,
        newest = newest,
        perHour = if (span >= MIN_RATE_SPAN_MILLIS) size * MILLIS_PER_HOUR.toDouble() / span else null,
        bySource = map { it.source }.counted(),
        byType = mapNotNull { it.payloadType }.counted(),
        byRoute = mapNotNull { it.routeType }.counted(),
        byHashSize = mapNotNull { it.hashSize }.counted().sortedBy { it.key },
        byHops = flood.map { it.path.size.coerceAtMost(MAX_HOP_BUCKET) }.counted().sortedBy { it.key },
        bySfTier = mapNotNull { it.sfTier }.counted(),
        topRepeaters = flood.mapNotNull { it.lastRepeater }.counted(TOP_LIMIT),
        topSenders = mapNotNull { it.senderName }.counted(TOP_LIMIT),
        byChannel =
        groupTexts
            .map { row ->
                row.groupText?.channel
                    ?: row.channelHash?.let { "0x" + it.toString(HEX).uppercase().padStart(2, '0') }
                    ?: "?"
            }
            .counted(),
        groupTexts = groupTexts.size,
        groupTextsDecoded = groupTexts.count { it.isDecoded },
        averageRssi = rssi.takeIf { it.isNotEmpty() }?.average(),
        averageSnr = snr.takeIf { it.isNotEmpty() }?.map { it.toDouble() }?.average(),
        activity = activity.toList(),
    )
}

/** Flood packets with this many repeaters or more share one bar. */
const val MAX_HOP_BUCKET = 4
const val ACTIVITY_HOURS = 24
private const val TOP_LIMIT = 8
private const val HEX = 16
private const val MILLIS_PER_HOUR = 3_600_000L
private const val MIN_RATE_SPAN_MILLIS = 60_000L
