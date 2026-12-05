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
package org.meshtastic.feature.messaging.games.fleet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FleetProtocolTest {

    @Test
    fun `jentastic carry result and next attack round trips`() {
        val first = FleetCommand.Turn(JENTASTIC_ID, turn = 1, result = null, attack = 37)
        val response =
            FleetCommand.Turn(
                JENTASTIC_ID,
                turn = 2,
                result = FleetShotResult(hit = true, sunkShipLength = 3),
                attack = 81,
            )

        assertEquals("JFLEET/1 a1b2c3 turn 1 none ${fleetCoordinate(37)}", JFleetProtocol.encode(first))
        assertEquals("JFLEET/1 a1b2c3 turn 2 sunk3 ${fleetCoordinate(81)}", JFleetProtocol.encode(response))
        assertEquals(first, JFleetProtocol.decode(JFleetProtocol.encode(first)))
        assertEquals(response, JFleetProtocol.decode(JFleetProtocol.encode(response)))
    }

    @Test
    fun `jentastic terminal result has no attack`() {
        val win =
            FleetCommand.Turn(
                JENTASTIC_ID,
                turn = 9,
                result = FleetShotResult(hit = true, allShipsSunk = true),
                attack = null,
            )

        assertEquals("JFLEET/1 a1b2c3 turn 9 win -", JFleetProtocol.encode(win))
        assertEquals(win, JFleetProtocol.decode(JFleetProtocol.encode(win)))
    }

    @Test
    fun `jentastic channel invite carries the target`() {
        val command = FleetCommand.Invite(JENTASTIC_ID, FleetTransport.GAMES_CHANNEL, TARGET_ID)
        val wire = JFleetProtocol.encode(command)

        assertEquals("JFLEET/1 a1b2c3 invite channel $TARGET_ID", wire)
        assertEquals(command, JFleetProtocol.decode(wire))
    }

    @Test
    fun `jentastic reactions round trip`() {
        for (reaction in FleetReaction.entries) {
            val command = FleetCommand.Reaction(JENTASTIC_ID, 2, reaction)
            assertEquals(command, JFleetProtocol.decode(JFleetProtocol.encode(command)))
        }
    }

    @Test
    fun `every board cell survives a coordinate round trip`() {
        for (cell in 0 until FLEET_BOARD_CELLS) {
            assertEquals(cell, parseFleetCoordinate(fleetCoordinate(cell)), "cell $cell")
        }
        assertNull(parseFleetCoordinate("K1"))
        assertNull(parseFleetCoordinate("A0"))
        assertNull(parseFleetCoordinate("A11"))
    }

    @Test
    fun `legacy wire strings still decode`() {
        assertEquals(
            FleetCommand.Invite(LEGACY_ID, FleetTransport.DIRECT),
            LegacyFleetProtocol.decode("FLEET/1|I|$LEGACY_ID"),
        )
        assertEquals(
            FleetCommand.Turn(LEGACY_ID, 2, FleetShotResult(hit = true, sunkShipLength = 3), 81),
            LegacyFleetProtocol.decode("FLEET/1|T|$LEGACY_ID|2|S3|81"),
        )
        assertEquals(
            FleetCommand.Turn(LEGACY_ID, 5, FleetShotResult(hit = true, sunkShipLength = 2, allShipsSunk = true), null),
            LegacyFleetProtocol.decode("FLEET/1|T|$LEGACY_ID|5|W2|-"),
        )
        assertEquals(
            FleetCommand.Reaction(LEGACY_ID, 2, FleetReaction.GG),
            LegacyFleetProtocol.decode("FLEET/1|E|$LEGACY_ID|2|GG"),
        )
    }

    @Test
    fun `legacy commands round trip`() {
        val commands =
            listOf(
                FleetCommand.Invite(LEGACY_ID, FleetTransport.DIRECT),
                FleetCommand.Accept(LEGACY_ID),
                FleetCommand.Decline(LEGACY_ID),
                FleetCommand.Resign(LEGACY_ID),
                FleetCommand.Turn(LEGACY_ID, 4, FleetShotResult(hit = false), 19),
                FleetCommand.Reaction(LEGACY_ID, 1, FleetReaction.HIT),
            )
        for (command in commands) {
            assertEquals(
                command,
                LegacyFleetProtocol.decode(LegacyFleetProtocol.encode(command)),
                "round trip: $command",
            )
        }
    }

    @Test
    fun `the facade reports the decoded dialect`() {
        val jentastic = FleetProtocol.decode("JFLEET/1 a1b2c3 accept")
        assertEquals(FleetDialect.JENTASTIC_V1, jentastic?.dialect)
        assertIs<FleetCommand.Accept>(jentastic?.command)

        val legacy = FleetProtocol.decode("FLEET/1|A|$LEGACY_ID")
        assertEquals(FleetDialect.LEGACY_V1, legacy?.dialect)
        assertIs<FleetCommand.Accept>(legacy?.command)
    }

    @Test
    fun `a jentastic turn is shorter than the legacy encoding`() {
        val command = FleetCommand.Turn(JENTASTIC_ID, 2, FleetShotResult(hit = true, sunkShipLength = 3), 81)
        val jentastic = JFleetProtocol.encode(command)
        val legacy = LegacyFleetProtocol.encode(FleetCommand.Turn(LEGACY_ID, 2, command.result, 81))

        assertTrue(jentastic.length < legacy.length, "$jentastic should be shorter than $legacy")
    }

    @Test
    fun `unknown versions and malformed commands are ignored`() {
        assertNull(FleetProtocol.decode("JFLEET/2 a1b2c3 accept"))
        assertNull(FleetProtocol.decode("JFLEET/1 a1b2c3 turn 0 none A1"))
        assertNull(FleetProtocol.decode("JFLEET/1 a1b2c3 turn 1 none K1"))
        assertNull(FleetProtocol.decode("JFLEET/1 a1b2c3 turn 1 win A1"))
        assertNull(FleetProtocol.decode("JFLEET/1 a1b2c3 react 0 gg"))
        assertNull(FleetProtocol.decode("JFLEET/1 a1b2c3 invite channel nope"))
        assertNull(FleetProtocol.decode("FLEET/1|T|$LEGACY_ID|1|-|100"))
        assertNull(FleetProtocol.decode("FLEET/1|E|$LEGACY_ID|0|GG"))
        assertNull(FleetProtocol.decode("hello"))
    }

    @Test
    fun `legacy has no channel transport`() {
        val channelInvite = FleetCommand.Invite(LEGACY_ID, FleetTransport.GAMES_CHANNEL, TARGET_ID)

        assertTrue(runCatching { LegacyFleetProtocol.encode(channelInvite) }.isFailure)
    }

    private companion object {
        const val JENTASTIC_ID = "a1b2c3"
        const val LEGACY_ID = "0123456789abcdef"
        const val TARGET_ID = "!d4e5f6a7"
    }
}
