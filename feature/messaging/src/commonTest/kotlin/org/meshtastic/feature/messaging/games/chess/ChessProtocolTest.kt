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
package org.meshtastic.feature.messaging.games.chess

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChessProtocolTest {

    @Test
    fun `jentastic direct invite round trips`() {
        val command = ChessCommand.Invite(JENTASTIC_ID, ChessTransport.DIRECT)
        val wire = JChessProtocol.encode(command)

        assertEquals("JCHESS/1 a1b2c3 invite dm", wire)
        assertEquals(command, JChessProtocol.decode(wire))
    }

    @Test
    fun `jentastic channel invite carries the target and round trips`() {
        val command = ChessCommand.Invite(JENTASTIC_ID, ChessTransport.GAMES_CHANNEL, TARGET_ID)
        val wire = JChessProtocol.encode(command)

        assertEquals("JCHESS/1 a1b2c3 invite channel $TARGET_ID", wire)
        assertEquals(command, JChessProtocol.decode(wire))
    }

    @Test
    fun `jentastic move round trips`() {
        val command = ChessCommand.Move(JENTASTIC_ID, ply = 7, move = move("e2e4"))
        val wire = JChessProtocol.encode(command)

        assertEquals("JCHESS/1 a1b2c3 move 7 e2e4", wire)
        assertEquals(command, JChessProtocol.decode(wire))
    }

    @Test
    fun `jentastic move run round trips`() {
        val command =
            ChessCommand.Moves(JENTASTIC_ID, startPly = 12, moves = listOf(move("e2e4"), move("e7e5"), move("g1f3")))
        val wire = JChessProtocol.encode(command)

        assertEquals("JCHESS/1 a1b2c3 moves 12 e2e4 e7e5 g1f3", wire)
        assertEquals(command, JChessProtocol.decode(wire))
    }

    @Test
    fun `a jentastic move is shorter than the legacy encoding`() {
        val jentastic = JChessProtocol.encode(ChessCommand.Move(JENTASTIC_ID, 1, move("e2e4")))
        val legacy = LegacyChessProtocol.encode(ChessCommand.Move(LEGACY_ID, 1, move("e2e4")))

        assertTrue(jentastic.length < legacy.length, "$jentastic should be shorter than $legacy")
    }

    @Test
    fun `legacy invite accept move resign and draw round trip`() {
        val commands =
            listOf(
                ChessCommand.Invite(LEGACY_ID, ChessTransport.DIRECT),
                ChessCommand.Accept(LEGACY_ID),
                ChessCommand.Decline(LEGACY_ID),
                ChessCommand.Move(LEGACY_ID, 3, move("e7e8q")),
                ChessCommand.Resign(LEGACY_ID),
                ChessCommand.DrawOffer(LEGACY_ID),
                ChessCommand.DrawAccept(LEGACY_ID),
                ChessCommand.DrawDecline(LEGACY_ID),
                ChessCommand.DrawClaim(LEGACY_ID, ClaimableDraw.THREEFOLD_REPETITION),
                ChessCommand.Timeout(LEGACY_ID, 9, ChessSide.BLACK),
            )

        for (command in commands) {
            assertEquals(
                command,
                LegacyChessProtocol.decode(LegacyChessProtocol.encode(command)),
                "round trip: $command",
            )
        }
    }

    @Test
    fun `legacy decoder accepts the reference wire strings`() {
        assertEquals(
            ChessCommand.Invite(LEGACY_ID, ChessTransport.DIRECT),
            LegacyChessProtocol.decode("CHESS/1|I|$LEGACY_ID"),
        )
        assertEquals(
            ChessCommand.Move(LEGACY_ID, 1, move("e2e4")),
            LegacyChessProtocol.decode("CHESS/1|M|$LEGACY_ID|1|e2e4"),
        )
        assertEquals(
            ChessCommand.Timeout(LEGACY_ID, 4, ChessSide.WHITE),
            LegacyChessProtocol.decode("CHESS/1|T|$LEGACY_ID|4|w"),
        )
    }

    @Test
    fun `the facade reports which dialect it decoded`() {
        val jentastic = ChessProtocol.decode("JCHESS/1 a1b2c3 accept")
        assertEquals(ChessDialect.JENTASTIC_V1, jentastic?.dialect)
        assertIs<ChessCommand.Accept>(jentastic?.command)

        val legacy = ChessProtocol.decode("CHESS/1|A|$LEGACY_ID")
        assertEquals(ChessDialect.LEGACY_V1, legacy?.dialect)
        assertIs<ChessCommand.Accept>(legacy?.command)
    }

    @Test
    fun `unknown versions and malformed commands are ignored`() {
        assertNull(ChessProtocol.decode("JCHESS/2 a1b2c3 accept"))
        assertNull(ChessProtocol.decode("JCHESS/1 a1b2c3 move 0 e2e4"))
        assertNull(ChessProtocol.decode("JCHESS/1 a1b2c3 move 1 e9e4"))
        assertNull(ChessProtocol.decode("JCHESS/1 a1b2c3 invite channel not-a-node"))
        assertNull(ChessProtocol.decode("hello there"))
        assertNull(ChessProtocol.decode("CHESS/1|M|short|1|e2e4"))
    }

    @Test
    fun `legacy has no channel transport`() {
        val channelInvite = ChessCommand.Invite(LEGACY_ID, ChessTransport.GAMES_CHANNEL, TARGET_ID)

        assertTrue(runCatching { LegacyChessProtocol.encode(channelInvite) }.isFailure)
    }

    private fun move(uci: String): ChessMove = requireNotNull(ChessMove.fromUci(uci))

    private companion object {
        const val JENTASTIC_ID = "a1b2c3"
        const val LEGACY_ID = "a1b2c3d4e5f60708"
        const val TARGET_ID = "!d4e5f6a7"
    }
}
