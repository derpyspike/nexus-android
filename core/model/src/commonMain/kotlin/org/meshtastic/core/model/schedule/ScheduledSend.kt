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
package org.meshtastic.core.model.schedule

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/** What became of a text the app was asked to send later. */
enum class ScheduledSendStatus {
    /** Still waiting for its time. */
    PENDING,

    /** Handed to the radio queue at its time. */
    SENT,

    /** Its time passed while the app was not running; it was not sent late. */
    MISSED,

    /** Its time came but there was nowhere to send it: the conversation or the Nexus channel is gone. */
    REFUSED,
}

/**
 * A text the app holds and sends at [dueAt] (epoch milliseconds). [contactKey] is the conversation it goes to; null
 * makes it a Nexus command, which goes out on whatever the Nexus channel is at that moment.
 */
@Serializable
data class ScheduledSend(
    val id: Long,
    val dueAt: Long,
    val text: String,
    val contactKey: String? = null,
    val status: ScheduledSendStatus = ScheduledSendStatus.PENDING,
    val createdAt: Long = 0,
)

/** How long after its time a text is still sent; later than this it is marked missed instead. */
const val SCHEDULED_SEND_GRACE_MS = 5 * 60_000L

/** The longest wait the form accepts: a week. */
const val SCHEDULED_SEND_MAX_MINUTES = 7 * 24 * 60

/** How many settled entries are kept for looking back. */
const val SCHEDULED_SEND_KEPT = 30

private const val MS_PER_MINUTE = 60_000L
private val json = Json { ignoreUnknownKeys = true }
private val CLOCK_TIME = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$")

fun encodeScheduledSends(items: List<ScheduledSend>): String = json.encodeToString(items)

/** The stored list, or nothing when the text is empty or not a list this version wrote. */
fun decodeScheduledSends(raw: String): List<ScheduledSend> {
    if (raw.isBlank()) return emptyList()
    return try {
        json.decodeFromString<List<ScheduledSend>>(raw)
    } catch (_: SerializationException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }
}

/** What to do with a pending entry now. */
enum class ScheduledSendStep {
    WAIT,
    SEND,
    MISS,
}

/** Sends inside the grace window after [ScheduledSend.dueAt], waits before it, and gives up after it. */
fun ScheduledSend.stepAt(nowMillis: Long): ScheduledSendStep = when {
    nowMillis < dueAt -> ScheduledSendStep.WAIT
    nowMillis - dueAt <= SCHEDULED_SEND_GRACE_MS -> ScheduledSendStep.SEND
    else -> ScheduledSendStep.MISS
}

/** The list with a new entry, the oldest settled entries dropped beyond [SCHEDULED_SEND_KEPT]. */
fun List<ScheduledSend>.trimmed(): List<ScheduledSend> {
    val (pending, settled) = partition { it.status == ScheduledSendStatus.PENDING }
    return pending.sortedBy { it.dueAt } + settled.sortedByDescending { it.dueAt }.take(SCHEDULED_SEND_KEPT)
}

/** [minutes] from [now] in epoch milliseconds, or null when it is not between one minute and a week. */
fun dueAtInMinutes(minutes: String, now: Instant): Long? = minutes
    .trim()
    .toIntOrNull()
    ?.takeIf { it in 1..SCHEDULED_SEND_MAX_MINUTES }
    ?.let {
        now.toEpochMilliseconds() + it * MS_PER_MINUTE
    }

/**
 * The next time the local clock in [zone] shows [time] (`HH:MM`), in epoch milliseconds: today when that is still
 * ahead, otherwise tomorrow. Null when [time] is not a clock time.
 */
fun dueAtClockTime(time: String, now: Instant, zone: TimeZone): Long? {
    val match = CLOCK_TIME.matchEntire(time.trim()) ?: return null
    val clock = LocalTime(match.groupValues[1].toInt(), match.groupValues[2].toInt())
    val today = now.toLocalDateTime(zone).date
    val candidate = LocalDateTime(today, clock).toInstant(zone)
    val due = if (candidate > now) candidate else LocalDateTime(today.plus(1, DateTimeUnit.DAY), clock).toInstant(zone)
    return due.toEpochMilliseconds()
}
