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
package org.meshtastic.feature.node.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JenCoreCommandTest {

    @Test
    fun `simple commands run through the local Nexus interface`() {
        assertEquals("/nexus-local JC STATUS", JenCoreCommand.STATUS.format())
        assertEquals("/nexus-local JC NEIGHBORS", JenCoreCommand.NEIGHBORS.format())
    }

    @Test
    fun `trace and ping carry the selected hash size`() {
        assertEquals("/nexus-local JC TRACE 2 aabb", jenCoreTraceCommand(2, "aabb"))
        assertEquals("/nexus-local JC PING NEIGHBOR 3 4", jenCorePingCommand("NEIGHBOR 3", 4))
    }

    @Test
    fun `hex input accepts separators and normalizes case`() {
        assertEquals("aabbcc", jenCoreHexOrNull(" AA:bb cc "))
    }

    @Test
    fun `text that merely contains hex digits is rejected instead of stripped`() {
        // Stripping would have sent "eb12".
        assertNull(jenCoreHexOrNull("NEIGHBOR 12"))
        assertNull(jenCoreTracePathOrNull("NEIGHBOR 12", 1))
        assertNull(jenCoreHexOrNull("aabb; reboot"))
        assertNull(jenCoreHexOrNull(""))
    }

    @Test
    fun `non-ASCII digits are not hex`() {
        assertNull(jenCoreHexOrNull("\u0661\u0662"))
    }

    @Test
    fun `a trace path must be whole hashes of the selected size`() {
        assertEquals("aabbccdd", jenCoreTracePathOrNull("aabbccdd", 2))
        assertEquals("aabbccdd", jenCoreTracePathOrNull("aabbccdd", 4))
        assertNull(jenCoreTracePathOrNull("aabbcc", 2))
        assertNull(jenCoreTracePathOrNull("aab", 1))
    }

    @Test
    fun `a hex input longer than the cap is rejected`() {
        assertEquals(JENCORE_MAX_HEX_CHARS, jenCoreHexOrNull("ab".repeat(JENCORE_MAX_HEX_CHARS / 2))?.length)
        assertNull(jenCoreHexOrNull("ab".repeat(JENCORE_MAX_HEX_CHARS / 2 + 1)))
    }

    @Test
    fun `a ping target is a neighbor index or whole hex bytes`() {
        assertEquals("NEIGHBOR 7", jenCorePingTargetOrNull("  neighbor   7 "))
        assertEquals("a1b2", jenCorePingTargetOrNull("A1 B2"))
        assertNull(jenCorePingTargetOrNull("a1b"))
        assertNull(jenCorePingTargetOrNull("NEIGHBOR"))
        assertNull(jenCorePingTargetOrNull("NEIGHBOR 12 extra"))
    }
}
