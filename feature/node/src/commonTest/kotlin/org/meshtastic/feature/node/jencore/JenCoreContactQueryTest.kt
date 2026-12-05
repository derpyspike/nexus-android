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

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.RawTunnelContact
import kotlin.test.Test
import kotlin.test.assertEquals

class JenCoreContactQueryTest {

    private fun contact(
        key: String,
        name: String,
        type: Int? = 1,
        lastHeard: Long = 0,
        path: List<ByteString> = emptyList(),
        rssi: Int? = null,
        snr: Float? = null,
    ) = RawTunnelContact(
        publicKey = key.decodeHex(),
        name = name,
        nodeType = type,
        lastHeard = lastHeard,
        senderHash = null,
        pathHashes = path,
        rssi = rssi,
        snr = snr,
    )

    private val hop = "aa".decodeHex()
    private val alice = contact("a1b2", "Alice", type = 1, lastHeard = 300, rssi = -90)
    private val bob = contact("b3c4", "bob", type = 1, lastHeard = 100, path = listOf(hop), rssi = -60)
    private val hill = contact("c5d6", "Hill repeater", type = 2, lastHeard = 200, path = listOf(hop, hop))
    private val room = contact("d7e8", "Room", type = 3, lastHeard = 50)
    private val mystery = contact("e9f0", "Mystery", type = null, lastHeard = 999)
    private val all = listOf(alice, bob, hill, room, mystery)

    private fun names(query: ContactQuery) = all.groupedBy(query).map { g -> g.nodeType to g.contacts.map { it.name } }

    @Test
    fun `groups run repeaters then rooms then chat with unknown last`() {
        assertEquals(
            listOf(
                2 to listOf("Hill repeater"),
                3 to listOf("Room"),
                1 to listOf("Alice", "bob"),
                null to listOf("Mystery"),
            ),
            names(ContactQuery()),
        )
    }

    @Test
    fun `text matches the name or the public key without regard to case`() {
        assertEquals(listOf(1 to listOf("bob")), names(ContactQuery(text = " BOB ")))
        assertEquals(listOf(2 to listOf("Hill repeater")), names(ContactQuery(text = "C5D")))
    }

    @Test
    fun `type filter can select the contacts with no known type`() {
        assertEquals(listOf(null to listOf("Mystery")), names(ContactQuery(filterByType = true, nodeType = null)))
        assertEquals(listOf(1 to listOf("Alice", "bob")), names(ContactQuery(filterByType = true, nodeType = 1)))
    }

    @Test
    fun `direct only keeps contacts whose advert arrived with an empty path`() {
        assertEquals(
            listOf(3 to listOf("Room"), 1 to listOf("Alice"), null to listOf("Mystery")),
            names(ContactQuery(directOnly = true)),
        )
    }

    @Test
    fun `name sort ignores case and signal sort puts missing readings last`() {
        val chat = ContactQuery(filterByType = true, nodeType = 1)
        val noReading = contact("ffff", "Zed", type = 1)
        assertEquals(
            listOf("Alice", "bob"),
            all.groupedBy(chat.copy(sort = ContactSort.NAME)).single().contacts.map { it.name },
        )
        assertEquals(
            listOf("bob", "Alice", "Zed"),
            (all + noReading).groupedBy(chat.copy(sort = ContactSort.SIGNAL)).single().contacts.map { it.name },
        )
    }

    @Test
    fun `type counts follow the group order`() {
        assertEquals(listOf(2 to 1, 3 to 1, 1 to 2, null to 1), all.typeCounts())
    }

    @Test
    fun `clock offsets show a sign and their two largest units`() {
        assertEquals("+0 s", formatClockOffset(0))
        assertEquals("+3 s", formatClockOffset(3))
        assertEquals("-2 min 5 s", formatClockOffset(-125))
        assertEquals("+1 h", formatClockOffset(3_600))
        assertEquals("+4 d 6 h", formatClockOffset(4 * 86_400L + 6 * 3_600 + 59))
        assertEquals("-26 y 325 d", formatClockOffset(-(26 * 31_536_000L + 325 * 86_400L + 12)))
    }

    @Test
    fun `a clock is flagged only beyond five minutes either way`() {
        fun withOffset(seconds: Long) = alice.copy(lastHeard = 1_000_000, advertTimestamp = 1_000 + seconds)

        assertEquals(false, withOffset(300).clockIsOff)
        assertEquals(true, withOffset(301).clockIsOff)
        assertEquals(true, withOffset(-301).clockIsOff)
        assertEquals(false, alice.clockIsOff)
    }

    @Test
    fun `hash width is written the way MeshCore clients write it`() {
        assertEquals("2B", alice.copy(hashSize = 2).hashSizeLabel)
        assertEquals(null, alice.hashSizeLabel)
    }
}
