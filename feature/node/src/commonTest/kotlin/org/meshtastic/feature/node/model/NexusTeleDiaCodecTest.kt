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

import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import org.meshtastic.core.model.TeleDiaPart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The firmware's own test vector (test/test_teledia_codec): 73 B sent by node !38925126 on 2026-12-12. */
class NexusTeleDiaCodecTest {
    private val vector =
        (
            "163f51041f100f18da8003db80c3c1b60894c722da0007c0070260acf46836614d5b9366a658801c308147c1dc533b" +
                "d303897400038f0280aaa5d227217869f008e0c710f6051c8c69"
            )
            .decodeHex()
            .toByteArray()

    private fun NexusTeleDiaDay.at(series: NexusTeleDiaSeries, minute: Int) =
        series(series).first { it.minute == minute }.value

    private fun NexusTeleDiaDay.series(series: NexusTeleDiaSeries) = this.series[series].orEmpty()

    @Test
    fun theVectorSentOnAirDecodesAsTheFirmwareSays() {
        assertEquals(73, vector.size)
        assertEquals(0x698c, nexusTeleDiaCrc16(vector, vector.size - 2))
        val day = assertNotNull(decodeNexusTeleDia(vector)).single()
        assertEquals(20799, day.dayNumber)
        assertEquals(60, day.utcOffsetMinutes)
        assertEquals(1, day.flags)
        val counts = listOf(8, 15, 20, 13, 5, 0, 0, 0, 0, 0, 0, 0)
        NexusTeleDiaSeries.entries.forEachIndexed { index, series ->
            assertEquals(counts[index], day.series(series).size, series.name)
        }
        assertEquals(91, day.at(NexusTeleDiaSeries.TEMP, 180))
        assertEquals(56, day.at(NexusTeleDiaSeries.TEMP, 360))
        assertEquals(76, day.at(NexusTeleDiaSeries.TEMP, 600))
        assertEquals(960, day.at(NexusTeleDiaSeries.INA, 180))
        assertEquals(888, day.at(NexusTeleDiaSeries.INA, 600))
        assertEquals(60, day.at(NexusTeleDiaSeries.CHUTIL, 200))
        assertEquals(140, day.at(NexusTeleDiaSeries.CHUTIL, 580))
        assertEquals(30, day.at(NexusTeleDiaSeries.AIRTIME, 210))
        assertEquals(280, day.at(NexusTeleDiaSeries.AIRTIME, 570))
        assertEquals(6392, day.at(NexusTeleDiaSeries.VOLT, 120))
        assertEquals(6120, day.at(NexusTeleDiaSeries.VOLT, 600))
    }

    @Test
    fun aDamagedMessageIsRefused() {
        val bad = vector.copyOf().also { it[10] = (it[10].toInt() xor 0x01).toByte() }
        assertNull(decodeNexusTeleDia(bad))
        assertNull(decodeNexusTeleDia(vector.copyOf(3)))
    }

    private fun part(sender: Int, time: Long, id: Int, index: Int, count: Int, data: ByteArray) =
        NexusTeleDiaReceivedPart(sender, "N$sender", time, TeleDiaPart(id, index, count, data.toByteString()))

    @Test
    fun partsAreJoinedInOrderAndDuplicatesCountOnce() {
        val a = vector.copyOfRange(0, 40)
        val b = vector.copyOfRange(40, vector.size)
        val messages =
            nexusTeleDiaMessages(
                listOf(
                    part(7, 2_000, 0x10, 1, 2, b),
                    part(7, 1_000, 0x10, 0, 2, a),
                    part(7, 2_500, 0x10, 1, 2, b),
                ),
            )
        val message = messages.single()
        assertTrue(message.complete)
        assertEquals(73, message.sizeBytes)
        assertEquals(20799, message.days!!.single().dayNumber)
    }

    @Test
    fun aMissingPartIsShownNotGuessed() {
        val message = nexusTeleDiaMessages(listOf(part(7, 1_000, 0x10, 0, 3, vector.copyOf(10)))).single()
        assertEquals(listOf(1, 2), message.missingParts)
        assertNull(message.days)
    }

    @Test
    fun theSameIdADayLaterIsAnotherMessage() {
        val day = 24 * 60 * 60 * 1000L
        val messages =
            nexusTeleDiaMessages(listOf(part(7, 1_000, 0x10, 0, 1, vector), part(7, 1_000 + day, 0x10, 0, 1, vector)))
        assertEquals(2, messages.size)
        assertEquals(1_000 + day, messages.first().time)
    }
}
