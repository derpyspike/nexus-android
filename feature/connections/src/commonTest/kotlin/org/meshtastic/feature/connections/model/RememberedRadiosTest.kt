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
package org.meshtastic.feature.connections.model

import org.meshtastic.core.testing.TestDataFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class RememberedRadiosTest {
    private val node = TestDataFactory.createTestNode(num = 0x0a1b2c3d, longName = "Jenny Base", shortName = "JB")
    private val tcp = DeviceListEntry.Tcp(name = "Meshtastic", fullAddress = "t192.168.1.50")

    @Test
    fun `a live node is learned under the normalised address`() {
        val learned = RememberedRadios.learn(emptyMap(), listOf(tcp.copy(node = node)))

        assertEquals(
            mapOf("T192.168.1.50" to RememberedRadio("T192.168.1.50", 0x0a1b2c3d, "JB", "Jenny Base")),
            learned,
        )
    }

    @Test
    fun `nothing new leaves the same map`() {
        val known = RememberedRadios.learn(emptyMap(), listOf(tcp.copy(node = node)))

        assertSame(known, RememberedRadios.learn(known, listOf(tcp.copy(node = node), tcp.copy(fullAddress = "t1"))))
    }

    @Test
    fun `an entry without a node gets the remembered badge`() {
        val known = RememberedRadios.learn(emptyMap(), listOf(tcp.copy(node = node)))

        val shown = assertNotNullNode(listOf(tcp).withRememberedRadios(known).single())
        assertEquals("JB", shown.user.short_name)
        assertEquals("Jenny Base", shown.user.long_name)
        assertEquals("!0a1b2c3d", shown.user.id)
        assertEquals(node.num, shown.num)
    }

    @Test
    fun `a live node wins over the remembered one`() {
        val known = RememberedRadios.learn(emptyMap(), listOf(tcp.copy(node = node)))
        val renamed = node.copy(user = node.user.newBuilder().short_name("NEW").build())

        assertEquals(
            "NEW",
            listOf(tcp.copy(node = renamed)).withRememberedRadios(known).single().node?.user?.short_name,
        )
    }

    @Test
    fun `a serial port neither learns nor borrows a badge`() {
        val port = DeviceListEntry.Usb(object : UsbDeviceData {}, "ttyACM0", "s/dev/ttyACM0", bonded = true)
        val known = mapOf("S/DEV/TTYACM0" to RememberedRadio("S/DEV/TTYACM0", 1, "OLD", "Old radio"))

        assertEquals(emptyMap(), RememberedRadios.learn(emptyMap(), listOf(port.copy(node = node))))
        assertNull(listOf(port).withRememberedRadios(known).single().node)
    }

    @Test
    fun `names with tabs and newlines survive a round trip`() {
        val radio = RememberedRadio("XAABBCC", -5, "A\tB", "line\nbreak")

        val back = RememberedRadios.decode(RememberedRadios.encode(listOf(radio)))

        assertEquals(mapOf("XAABBCC" to RememberedRadio("XAABBCC", -5, "A B", "line break")), back)
        assertEquals("!fffffffb", back.getValue("XAABBCC").toNode().user.id)
    }

    @Test
    fun `broken lines are skipped`() {
        assertEquals(emptyMap(), RememberedRadios.decode("only\tthree\tfields\nX\tnotanumber\ta\tb\n\n"))
    }

    private fun assertNotNullNode(entry: DeviceListEntry) = kotlin.test.assertNotNull(entry.node)
}
