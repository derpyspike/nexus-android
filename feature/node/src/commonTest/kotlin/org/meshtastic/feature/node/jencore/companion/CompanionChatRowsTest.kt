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

import org.meshtastic.core.model.CompanionChannel
import org.meshtastic.core.model.CompanionContact
import org.meshtastic.core.model.CompanionConversation
import org.meshtastic.core.model.CompanionData
import org.meshtastic.core.model.CompanionDelivery
import org.meshtastic.core.model.CompanionMessage
import org.meshtastic.core.model.MESHCORE_PUBLIC_KEY_HEX
import kotlin.test.Test
import kotlin.test.assertEquals

class CompanionChatRowsTest {
    private fun message(conversation: String, at: Long, outgoing: Boolean = false, sender: String? = null) =
        CompanionMessage(
            id = "$conversation$at",
            conversation = conversation,
            outgoing = outgoing,
            sender = sender,
            text = "t$at",
            timestamp = at / 1000,
            at = at,
            delivery = if (outgoing) CompanionDelivery.SENT else CompanionDelivery.RECEIVED,
        )

    @Test
    fun `chats are named counted and ordered with favourites first`() {
        val eevee = CompanionConversation.dm("aa".repeat(32))
        val umbreon = CompanionConversation.dm("bb".repeat(32))
        val public = CompanionConversation.channel(MESHCORE_PUBLIC_KEY_HEX)
        val data =
            CompanionData(
                contacts =
                listOf(
                    CompanionContact("aa".repeat(32), "Eevee", favourite = true),
                    CompanionContact("bb".repeat(32), "Umbreon"),
                ),
                messages =
                listOf(
                    message(eevee, 1_000),
                    message(umbreon, 5_000),
                    message(public, 3_000, sender = "Pikachu"),
                    message(public, 4_000, outgoing = true),
                ),
                lastRead = mapOf(public to 3_500),
            )

        val rows = chatRows(data)

        assertEquals(listOf("Eevee", "Umbreon", "Public"), rows.map { it.title })
        assertEquals(listOf(1, 1, 0), rows.map { it.unread })
        assertEquals("t4000", rows.last().preview)
    }

    @Test
    fun `channels without messages follow the chats by name and carry no time`() {
        val eevee = CompanionConversation.dm("aa".repeat(32))
        val public = CompanionConversation.channel(MESHCORE_PUBLIC_KEY_HEX)
        val data =
            CompanionData(
                contacts = listOf(CompanionContact("aa".repeat(32), "Eevee")),
                channels =
                listOf(
                    CompanionChannel("Public", MESHCORE_PUBLIC_KEY_HEX),
                    CompanionChannel("#zubat", "cc".repeat(16)),
                    CompanionChannel("#Abra", "dd".repeat(16)),
                ),
                messages = listOf(message(eevee, 1_000), message(public, 2_000, sender = "Pikachu")),
            )

        val rows = chatAndChannelRows(data)

        assertEquals(listOf("Public", "Eevee", "#Abra", "#zubat"), rows.map { it.title })
        assertEquals(listOf(2_000L, 1_000L, 0L, 0L), rows.map { it.at })
        assertEquals(rows.size, rows.map { it.conversation }.distinct().size)
    }
}
