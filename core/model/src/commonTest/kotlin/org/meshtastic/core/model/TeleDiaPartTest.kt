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

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TeleDiaPartTest {
    private fun tb(hex: String) = ("TB:".encodeUtf8().toByteArray() + hex.decodeHex().toByteArray()).toByteString()

    @Test
    fun aBinaryPartIsRead() {
        // "TB:" + id 0x1234 (little endian) + part 2 of 3 + three data bytes
        val part = parseTeleDiaPart(tb("341222aabbcc"))!!
        assertEquals(0x1234, part.messageId)
        assertEquals(2, part.part)
        assertEquals(3, part.partCount)
        assertEquals("aabbcc".decodeHex(), part.data)
    }

    @Test
    fun anOldBase91PartIsRead() {
        // id 0x1234, part 1 of 1, then the firmware's 73-byte test vector; encoded with a reference basE91 encoder.
        val text =
            "TD:" +
                """TzBthsaYpFRVzXct";<>WuCxD,^w1JqC/VQA48RZabm2@SDS9i7y^QKV"Q~6Q""" +
                """S!t[/+hayCA*#G:WDGhF?RA0RD^6(6*0"""
        val part = parseTeleDiaPart(text.encodeUtf8())!!
        assertEquals(0x1234, part.messageId)
        assertEquals(1, part.partCount)
        assertEquals(73, part.data.size)
        assertEquals("163f5104".decodeHex(), part.data.substring(0, 4))
    }

    @Test
    fun ordinaryTextIsNotAPart() {
        assertNull(parseTeleDiaPart("hello mesh".encodeUtf8()))
        assertNull(parseTeleDiaPart(tb("3412")))
        // part 3 of 2 cannot be
        assertNull(parseTeleDiaPart(tb("341231aa")))
        assertNull(parseTeleDiaPart(null as ByteString?))
    }
}
