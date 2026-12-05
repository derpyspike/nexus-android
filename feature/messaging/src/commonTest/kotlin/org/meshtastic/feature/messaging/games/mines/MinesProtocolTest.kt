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
package org.meshtastic.feature.messaging.games.mines

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MinesProtocolTest {

    @Test
    fun `jentastic direct invite round trips`() {
        val command = MinesCommand.Invite(JENTASTIC_ID, MinesTransport.DIRECT)
        val wire = JMinesProtocol.encode(command)

        assertEquals("JMINES/1 a1b2c3 invite dm", wire)
        assertEquals(command, JMinesProtocol.decode(wire))
    }

    @Test
    fun `jentastic channel invite carries the target`() {
        val command = MinesCommand.Invite(JENTASTIC_ID, MinesTransport.GAMES_CHANNEL, TARGET_ID)
        val wire = JMinesProtocol.encode(command)

        assertEquals("JMINES/1 a1b2c3 invite channel $TARGET_ID", wire)
        assertEquals(command, JMinesProtocol.decode(wire))
    }

    @Test
    fun `jentastic move and reveal use readable coordinates`() {
        val move = MinesCommand.Move(JENTASTIC_ID, turn = 3, cell = parseMinesCoordinate("C4")!!)
        assertEquals("JMINES/1 a1b2c3 move 3 C4", JMinesProtocol.encode(move))
        assertEquals(move, JMinesProtocol.decode("JMINES/1 a1b2c3 move 3 C4"))

        val safe = MinesCommand.Reveal(JENTASTIC_ID, turn = 3, cell = parseMinesCoordinate("C4")!!, value = 2)
        assertEquals("JMINES/1 a1b2c3 reveal 3 C4 2", JMinesProtocol.encode(safe))
        assertEquals(safe, JMinesProtocol.decode("JMINES/1 a1b2c3 reveal 3 C4 2"))

        val mine = MinesCommand.Reveal(JENTASTIC_ID, turn = 3, cell = parseMinesCoordinate("C4")!!, value = -1)
        assertEquals("JMINES/1 a1b2c3 reveal 3 C4 mine", JMinesProtocol.encode(mine))
        assertEquals(mine, JMinesProtocol.decode("JMINES/1 a1b2c3 reveal 3 C4 mine"))
    }

    @Test
    fun `jentastic sync carries the last applied turn`() {
        val command = MinesCommand.Sync(JENTASTIC_ID, turn = 9)
        val wire = JMinesProtocol.encode(command)

        assertEquals("JMINES/1 a1b2c3 sync 9", wire)
        assertEquals(command, JMinesProtocol.decode(wire))
    }

    @Test
    fun `every board cell survives a coordinate round trip`() {
        for (cell in 0 until MINES_CELLS) {
            assertEquals(cell, parseMinesCoordinate(minesCoordinate(cell)), "cell $cell")
        }
        assertNull(parseMinesCoordinate("G1"))
        assertNull(parseMinesCoordinate("A7"))
        assertNull(parseMinesCoordinate("A"))
    }

    @Test
    fun `legacy strings from the reference protocol still decode`() {
        assertEquals(
            MinesCommand.Invite(LEGACY_ID, MinesTransport.DIRECT),
            LegacyMinesProtocol.decode("MINES/1|I|$LEGACY_ID"),
        )
        assertEquals(
            MinesCommand.Move(LEGACY_ID, 3, 15),
            LegacyMinesProtocol.decode("MINES/1|M|$LEGACY_ID|3|15"),
        )
        assertEquals(
            MinesCommand.Reveal(LEGACY_ID, 3, 15, -1),
            LegacyMinesProtocol.decode("MINES/1|V|$LEGACY_ID|3|15|-1"),
        )
        assertEquals(MinesCommand.Sync(LEGACY_ID, 9), LegacyMinesProtocol.decode("MINES/1|S|$LEGACY_ID|9"))
    }

    @Test
    fun `legacy commands round trip`() {
        val commands =
            listOf(
                MinesCommand.Invite(LEGACY_ID, MinesTransport.DIRECT),
                MinesCommand.Accept(LEGACY_ID),
                MinesCommand.Decline(LEGACY_ID),
                MinesCommand.Resign(LEGACY_ID),
                MinesCommand.Sync(LEGACY_ID, 4),
                MinesCommand.Move(LEGACY_ID, 5, 20),
                MinesCommand.Reveal(LEGACY_ID, 5, 20, 3),
            )

        for (command in commands) {
            assertEquals(
                command,
                LegacyMinesProtocol.decode(LegacyMinesProtocol.encode(command)),
                "round trip: $command",
            )
        }
    }

    @Test
    fun `the facade reports the decoded dialect`() {
        val jentastic = MinesProtocol.decode("JMINES/1 a1b2c3 accept")
        assertEquals(MinesDialect.JENTASTIC_V1, jentastic?.dialect)
        assertIs<MinesCommand.Accept>(jentastic?.command)

        val legacy = MinesProtocol.decode("MINES/1|A|$LEGACY_ID")
        assertEquals(MinesDialect.LEGACY_V1, legacy?.dialect)
        assertIs<MinesCommand.Accept>(legacy?.command)
    }

    @Test
    fun `a jentastic reveal is shorter than the legacy encoding`() {
        val cell = parseMinesCoordinate("C4")!!
        val jentastic = JMinesProtocol.encode(MinesCommand.Reveal(JENTASTIC_ID, 3, cell, 2))
        val legacy = LegacyMinesProtocol.encode(MinesCommand.Reveal(LEGACY_ID, 3, cell, 2))

        assertTrue(jentastic.length < legacy.length, "$jentastic should be shorter than $legacy")
    }

    @Test
    fun `unknown versions and malformed commands are ignored`() {
        assertNull(MinesProtocol.decode("JMINES/2 a1b2c3 accept"))
        assertNull(MinesProtocol.decode("JMINES/1 a1b2c3 move 0 C4"))
        assertNull(MinesProtocol.decode("JMINES/1 a1b2c3 move 3 Z9"))
        assertNull(MinesProtocol.decode("JMINES/1 a1b2c3 reveal 3 C4 9"))
        assertNull(MinesProtocol.decode("JMINES/1 a1b2c3 invite channel nope"))
        assertNull(MinesProtocol.decode("MINES/1|M|short|1|2"))
        assertNull(MinesProtocol.decode("hello"))
    }

    @Test
    fun `legacy has no channel transport`() {
        val channelInvite = MinesCommand.Invite(LEGACY_ID, MinesTransport.GAMES_CHANNEL, TARGET_ID)

        assertTrue(runCatching { LegacyMinesProtocol.encode(channelInvite) }.isFailure)
    }

    private companion object {
        const val JENTASTIC_ID = "a1b2c3"
        const val LEGACY_ID = "a1b2c3d4e5f60708"
        const val TARGET_ID = "!d4e5f6a7"
    }
}
