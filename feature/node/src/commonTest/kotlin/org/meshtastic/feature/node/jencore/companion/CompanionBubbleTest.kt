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
package org.meshtastic.feature.node.jencore.companion

import org.meshtastic.core.model.CompanionDelivery
import org.meshtastic.core.model.CompanionMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CompanionBubbleTest {
    private fun message(at: Long, sender: String?, outgoing: Boolean = false) = CompanionMessage(
        id = "m$at",
        conversation = "c",
        outgoing = outgoing,
        sender = sender,
        text = "t",
        timestamp = at / 1000,
        at = at,
        delivery = if (outgoing) CompanionDelivery.SENT else CompanionDelivery.RECEIVED,
    )

    @Test
    fun `a sender keeps one hue in range whatever the case or spaces`() {
        val hue = senderHue("Eevee")
        assertEquals(hue, senderHue("  eevee "))
        assertTrue(hue in 0..359)
        assertNotEquals(senderHue("Eevee"), senderHue("Jenny"))
        assertTrue(listOf("a", "ab", "Dawn", "🦊 Fox", "").all { senderHue(it) in 0..359 })
    }

    @Test
    fun `initials take the first symbol of two words and keep emoji whole`() {
        assertEquals("JS", senderInitials("jenny sanchez base"))
        assertEquals("E", senderInitials("Eevee"))
        assertEquals("🦊F", senderInitials("🦊 fox"))
        assertEquals("?", senderInitials("  "))
    }

    @Test
    fun `a run breaks on another writer our side or a long pause`() {
        val minute = 60_000L
        val messages =
            listOf(
                message(0, "Eevee"),
                message(minute, "Eevee"),
                message(2 * minute, "Dawn"),
                message(3 * minute, null, outgoing = true),
                message(4 * minute, null, outgoing = true),
                message(20 * minute, null, outgoing = true),
            )
        assertEquals(listOf(true, false, true, true, false, true), runStarts(messages))
    }
}
