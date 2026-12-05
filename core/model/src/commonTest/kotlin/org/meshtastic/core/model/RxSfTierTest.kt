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
package org.meshtastic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RxSfTierTest {
    @Test
    fun `splits the SF from the low nibble and the tier from the high nibble`() {
        val sfTier = RxSfTier.of(0x38)!!

        assertEquals(8, sfTier.spreadingFactor)
        assertEquals(3, sfTier.tier)
        assertTrue(sfTier.isValid)
        assertEquals("SF8/T3", sfTier.compactLabel)
    }

    @Test
    fun `the main detector shows the SF alone`() {
        assertEquals("SF5", RxSfTier.of(0x05)?.compactLabel)
    }

    @Test
    fun `absent and zero mean no reading`() {
        assertNull(RxSfTier.of(null))
        assertNull(RxSfTier.of(0))
    }

    @Test
    fun `out of range values stay visible as their raw byte`() {
        val badSf = RxSfTier.of(0x0D)!!
        val badTier = RxSfTier.of(0x47)!!

        assertFalse(badSf.isValid)
        assertFalse(badTier.isValid)
        assertEquals("SF? 0x0D", badSf.compactLabel)
        assertEquals("SF? 0x47", badTier.compactLabel)
    }
}
