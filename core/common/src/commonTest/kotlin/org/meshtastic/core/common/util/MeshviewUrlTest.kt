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
package org.meshtastic.core.common.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MeshviewUrlTest {

    @Test
    fun `appends the packet id to the default instance`() {
        assertEquals(
            "https://meshview.meshtastic.es/packet/123456789",
            meshviewPacketUrl(DEFAULT_MESHVVIEW_BASE_URL, 123456789),
        )
    }

    @Test
    fun `writes a packet id with the top bit set as unsigned`() {
        // 0x9ABCDEF0 is -1698898192 as an Int; Meshview knows the packet as 2596069104.
        assertEquals(
            "https://meshview.example/packet/2596069104",
            meshviewPacketUrl("https://meshview.example", 0x9ABCDEF0.toInt()),
        )
    }

    @Test
    fun `trims whitespace and a trailing slash`() {
        assertEquals(
            "https://meshview.example/packet/42",
            meshviewPacketUrl("  https://meshview.example/  ", 42),
        )
    }

    @Test
    fun `keeps an instance path`() {
        assertEquals(
            "https://example.org/mesh/packet/7",
            meshviewPacketUrl("https://example.org/mesh", 7),
        )
    }

    @Test
    fun `accepts a local http instance`() {
        assertEquals("http://192.168.1.5:8080/packet/9", meshviewPacketUrl("http://192.168.1.5:8080", 9))
    }

    @Test
    fun `rejects blank scheme-less and non-http bases`() {
        assertNull(meshviewPacketUrl("", 1))
        assertNull(meshviewPacketUrl("meshview.example", 1))
        assertNull(meshviewPacketUrl("ftp://meshview.example", 1))
        assertNull(meshviewPacketUrl("https://", 1))
        assertNull(meshviewPacketUrl("https://exa mple.org", 1))
    }

    @Test
    fun `rejects a missing packet id`() {
        assertNull(meshviewPacketUrl(DEFAULT_MESHVVIEW_BASE_URL, 0))
    }
}
