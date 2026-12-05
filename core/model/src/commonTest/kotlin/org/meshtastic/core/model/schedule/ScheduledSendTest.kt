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

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class ScheduledSendTest {
    private val noon = Instant.parse("2026-11-28T12:00:00Z")
    private val utc = TimeZone.UTC

    @Test
    fun `the list survives being stored and read back`() {
        val items =
            listOf(
                ScheduledSend(1, 5000, "/nexus VERSION"),
                ScheduledSend(2, 6000, "hello", contactKey = "0^all", status = ScheduledSendStatus.SENT),
            )
        assertEquals(items, decodeScheduledSends(encodeScheduledSends(items)))
    }

    @Test
    fun `text that is not a stored list reads as nothing`() {
        assertEquals(emptyList(), decodeScheduledSends(""))
        assertEquals(emptyList(), decodeScheduledSends("not json"))
        assertEquals(emptyList(), decodeScheduledSends("{\"id\":1}"))
    }

    @Test
    fun `a text is sent inside the grace window and missed after it`() {
        val entry = ScheduledSend(1, dueAt = 10_000, text = "x")
        assertEquals(ScheduledSendStep.WAIT, entry.stepAt(9_999))
        assertEquals(ScheduledSendStep.SEND, entry.stepAt(10_000))
        assertEquals(ScheduledSendStep.SEND, entry.stepAt(10_000 + SCHEDULED_SEND_GRACE_MS))
        assertEquals(ScheduledSendStep.MISS, entry.stepAt(10_001 + SCHEDULED_SEND_GRACE_MS))
    }

    @Test
    fun `pending entries come first by time and old settled ones are dropped`() {
        val settled = (1L..40L).map { ScheduledSend(it, it * 10, "s$it", status = ScheduledSendStatus.SENT) }
        val pending = listOf(ScheduledSend(100, 900, "late"), ScheduledSend(101, 800, "soon"))
        val trimmed = (settled + pending).trimmed()
        assertEquals(listOf(101L, 100L), trimmed.take(2).map { it.id })
        assertEquals(2 + SCHEDULED_SEND_KEPT, trimmed.size)
        // The newest settled entries are the ones kept.
        assertEquals(40L, trimmed[2].id)
    }

    @Test
    fun `minutes from now must be between one minute and a week`() {
        assertEquals(noon.toEpochMilliseconds() + 90 * 60_000L, dueAtInMinutes(" 90 ", noon))
        assertNull(dueAtInMinutes("0", noon))
        assertNull(dueAtInMinutes("${SCHEDULED_SEND_MAX_MINUTES + 1}", noon))
        assertNull(dueAtInMinutes("soon", noon))
    }

    @Test
    fun `a clock time is today when still ahead and tomorrow otherwise`() {
        assertEquals(Instant.parse("2026-11-28T18:30:00Z").toEpochMilliseconds(), dueAtClockTime("18:30", noon, utc))
        assertEquals(Instant.parse("2026-11-29T08:05:00Z").toEpochMilliseconds(), dueAtClockTime("8:05", noon, utc))
        // Exactly now counts as passed.
        assertEquals(Instant.parse("2026-11-29T12:00:00Z").toEpochMilliseconds(), dueAtClockTime("12:00", noon, utc))
        assertNull(dueAtClockTime("24:00", noon, utc))
        assertNull(dueAtClockTime("7pm", noon, utc))
    }

    @Test
    fun `a clock time follows the phone's zone`() {
        val berlin = TimeZone.of("Europe/Berlin")
        // Noon UTC is 13:00 in Berlin in winter, so 13:30 local is half an hour away.
        assertEquals(noon.toEpochMilliseconds() + 30 * 60_000L, dueAtClockTime("13:30", noon, berlin))
    }
}
