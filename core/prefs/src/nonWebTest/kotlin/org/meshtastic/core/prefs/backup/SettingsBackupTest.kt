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
package org.meshtastic.core.prefs.backup

import org.meshtastic.core.prefs.store.booleanPrefsKey
import org.meshtastic.core.prefs.store.longPrefsKey
import org.meshtastic.core.prefs.store.prefsKeyFor
import org.meshtastic.core.prefs.store.stringSetPrefsKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SettingsBackupTest {
    private val stores =
        mapOf(
            "ui" to
                mapOf<String, Any>(
                    "theme" to 2,
                    "big-number" to 5_000_000_000L,
                    "one-as-long" to 1L,
                    "ratio" to 0.5,
                    "whole-double" to 3.0,
                    "flag" to true,
                    "nexus-channel-name" to "Jenny \"ops\"\nline two",
                    "tags" to setOf("b", "a"),
                ),
            "map" to emptyMap(),
        )

    @Test
    fun `every kind of value comes back as the same kind`() {
        val decoded = assertNotNull(decodeSettings(encodeSettings(stores)))
        assertEquals(stores, decoded.stores)
        assertEquals(0, decoded.skipped)
        // A Long that would fit an Int must still be a Long, or the store would file it under another key type.
        assertEquals(1L, decoded.stores.getValue("ui")["one-as-long"])
        assertEquals(3.0, decoded.stores.getValue("ui")["whole-double"])
    }

    @Test
    fun `a value of a shape no store holds is left out of the file`() {
        val text = encodeSettings(mapOf("ui" to mapOf("ok" to 1, "odd" to listOf(1, 2))))
        assertEquals(mapOf("ok" to 1), assertNotNull(decodeSettings(text)).stores["ui"])
    }

    @Test
    fun `entries that do not match their declared type are counted and skipped`() {
        val text =
            """{"format":"jentastic-settings","version":1,"stores":{"ui":{
            "a":{"t":"int","v":"7"},"b":{"t":"bool","v":1},"c":{"t":"mystery","v":1},"d":{"t":"string","v":"fine"}}}}"""
        val decoded = assertNotNull(decodeSettings(text))
        assertEquals(mapOf("d" to "fine"), decoded.stores["ui"])
        assertEquals(3, decoded.skipped)
    }

    @Test
    fun `other files are refused`() {
        assertNull(decodeSettings("not json"))
        assertNull(decodeSettings("{\"stores\":{}}"))
        assertNull(decodeSettings("{\"format\":\"jentastic-settings\",\"version\":99,\"stores\":{}}"))
        assertNull(decodeSettings("{\"type\":\"FeatureCollection\",\"features\":[]}"))
    }

    @Test
    fun `a restored value gets the key type its store uses`() {
        assertEquals(booleanPrefsKey("k"), prefsKeyFor("k", true))
        assertEquals(longPrefsKey("k"), prefsKeyFor("k", 1L))
        assertEquals(stringSetPrefsKey("k"), prefsKeyFor("k", setOf("a")))
        assertNull(prefsKeyFor("k", listOf("a")))
    }
}
