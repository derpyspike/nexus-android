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
package org.meshtastic.feature.connections.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceHeadlineTextTest {
    @Test
    fun `long name with the advertised name in parentheses`() {
        assertEquals("Jenny Base (Meshtastic_1a2b)", deviceHeadlineText("Jenny Base", "Meshtastic_1a2b"))
    }

    @Test
    fun `no long name shows the advertised name alone`() {
        assertEquals("Meshtastic_1a2b", deviceHeadlineText(" ", "Meshtastic_1a2b"))
    }

    @Test
    fun `the same or a blank advertised name adds no parentheses`() {
        assertEquals("Jenny Base", deviceHeadlineText("Jenny Base", "Jenny Base"))
        assertEquals("Jenny Base", deviceHeadlineText("Jenny Base", ""))
    }
}
