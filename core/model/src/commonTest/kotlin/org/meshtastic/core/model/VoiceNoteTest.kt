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

import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceNoteTest {
    @Test
    fun everyLengthSurvivesTheWireAndTheStoredText() {
        val random = Random(1)
        for (size in 1..VoiceNote.MAX_CODES) {
            val note = VoiceNote(List(size) { random.nextInt(8192) })
            assertEquals(note, VoiceNote.fromWire(note.toWire()))
            assertEquals(note, VoiceNote.fromText(note.toText()))
        }
    }

    @Test
    fun theLongestNoteFitsATextSizedPayload() {
        val note = VoiceNote(List(VoiceNote.MAX_CODES) { 8191 })
        assertTrue(note.toWire().size <= 200, "size=${note.toWire().size}")
        assertEquals("🎤 0:05", note.label)
    }

    @Test
    fun codesArePackedMostSignificantBitFirst() {
        // Fixed bytes: another client has to be able to read this.
        assertEquals("4a5602018008", VoiceNote(listOf(4097)).toWire().hex())
    }

    @Test
    fun numberedPacketsKeepTheirPlace() {
        val second = VoiceNote(List(VoiceNote.MAX_CODES) { it }, part = 1, partCount = 4)
        assertEquals(second, VoiceNote.fromWire(second.toWire()))
        assertEquals("🎤 0:05 (2/4)", second.label)
        assertNull(VoiceNote.fromWire(byteArrayOf(0x4a, 0x56, 2, 0x44, 0, 0).toByteString()))
    }

    @Test
    fun otherPayloadsAreNotVoice() {
        assertNull(VoiceNote.fromWire("TB:abc".encodeUtf8()))
        assertNull(VoiceNote.fromWire("JV".encodeUtf8()))
        assertNull(VoiceNote.fromWire(byteArrayOf(0x4a, 0x56, 1, 1, 0, 0).toByteString()))
        assertNull(VoiceNote.fromWire(byteArrayOf(0x4a, 0x56, 2, 1, 0).toByteString()))
        assertNull(VoiceNote.fromWire((byteArrayOf(0x4a, 0x56, 2, 1) + ByteArray(230)).toByteString()))
        assertNull(VoiceNote.fromText("🎤jv1:%%%"))
        assertEquals("hola", readableMessageText("hola"))
        assertNotNull(VoiceNote.fromText(VoiceNote(listOf(5)).toText()))
    }
}
