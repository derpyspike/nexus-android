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
package org.meshtastic.core.model.nexus

import org.meshtastic.proto.ChannelSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NexusCommandCatalogTest {

    private fun channel(name: String) = ChannelSettings.Builder().also { it.name = name }.build()

    @Test
    fun `automatic channel prefers Jenny over Nexus`() {
        assertEquals(1, nexusChannelIndex(listOf(channel("Nexus"), channel("Jenny"))))
        assertEquals(0, nexusChannelIndex(listOf(channel("nexus"), channel("Other"))))
        assertEquals(-1, nexusChannelIndex(listOf(channel("Other"))))
    }

    @Test
    fun `a chosen channel is used by name and never replaced`() {
        val channels = listOf(channel("Nexus"), channel("Ops"))
        assertEquals(1, nexusChannelIndex(channels, "ops"))
        assertEquals(-1, nexusChannelIndex(channels, "Gone"))
    }

    @Test
    fun `plain text and other slash words get nothing`() {
        assertTrue(nexusCompletions("hello").isEmpty())
        assertTrue(nexusCompletions("/other INF").isEmpty())
        assertTrue(nexusCompletions("/nexus INF\nmore").isEmpty())
    }

    @Test
    fun `the dispatch word completes first`() {
        val labels = nexusCompletions("/nexus-d").map { it.label }
        assertEquals(listOf("/nexus-device"), labels)
        assertEquals("/nexus-device ", nexusCompletions("/nexus-d").single().insert)
    }

    @Test
    fun `a command word completes after a plain dispatch word`() {
        val completion = nexusCompletions("/nexus-local FIREWALLS").single()
        assertEquals("FIREWALLSTATS", completion.label)
        assertEquals("/nexus-local ".length, completion.replaceFrom)
        assertEquals("FIREWALLSTATS ", completion.insert)
    }

    @Test
    fun `typing is matched without regard to case and by alias`() {
        assertEquals("HEAP", nexusCompletions("/nexus hea").first().label)
        assertTrue(nexusCompletions("/jt FW").any { it.label == "FIREWALLSTATS" })
    }

    @Test
    fun `a selector is skipped before the command word`() {
        assertTrue(nexusCompletions("/nexus-device !a1b2").isEmpty())
        val completion = nexusCompletions("/nexus-device !a1b2c3d4 HOPM").single()
        assertEquals("HOPMATRIX", completion.label)
        assertEquals("/nexus-device !a1b2c3d4 ".length, completion.replaceFrom)
    }

    @Test
    fun `a finished command shows its arguments as a hint that inserts nothing`() {
        val hint = nexusCompletions("/nexus SETHEX ").single()
        assertEquals("<hex>", hint.detail)
        assertEquals("", hint.insert)
        assertTrue(nexusCompletions("/nexus HEAP ").isEmpty())
    }

    @Test
    fun `command names are unique and upper case`() {
        val names = NEXUS_COMMANDS.map { it.name }
        assertEquals(names.size, names.toSet().size)
        assertTrue(names.all { it == it.uppercase() })
    }

    @Test
    fun `the OxiMesh commands and the sf prefix are offered`() {
        assertEquals("TIER", nexusCompletions("/nexus TIE").single().label)
        assertTrue(nexusCompletions("/nexus PRESETS").map { it.label }.containsAll(listOf("PRESETSCAN", "PRESETSWEEP")))
        assertEquals("/sf ", nexusCompletions("/s").single().insert)
        assertEquals("", nexusCompletions("/sf ").single().insert)
        assertTrue(nexusCompletions("/sf 7 hello").isEmpty())
    }
}
