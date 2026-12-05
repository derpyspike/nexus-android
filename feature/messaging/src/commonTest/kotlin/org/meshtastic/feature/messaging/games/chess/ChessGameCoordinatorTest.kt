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

import dev.mokkery.MockMode
import dev.mokkery.mock
import kotlinx.coroutines.test.runTest
import org.meshtastic.core.model.ContactKey
import org.meshtastic.core.model.Node
import org.meshtastic.core.repository.PacketRepository
import org.meshtastic.core.repository.usecase.SendMessageOutcome
import org.meshtastic.core.repository.usecase.SendMessageUseCase
import org.meshtastic.core.testing.FakeNodeRepository
import org.meshtastic.core.testing.FakeRadioConfigRepository
import org.meshtastic.proto.ChannelSet
import org.meshtastic.proto.ChannelSettings
import org.meshtastic.proto.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChessGameCoordinatorTest {

    private val packetRepository = mock<PacketRepository>(MockMode.autofill)
    private val sendMessageUseCase = CapturingSendMessageUseCase()
    private val radioConfigRepository = FakeRadioConfigRepository()
    private val ourNode = Node(num = 1, user = User.Builder().also { it.id = "!00000001" }.build())
    private val opponent =
        Node(
            num = 2,
            user =
            User.Builder()
                .also {
                    it.id = "!00000002"
                    it.long_name = "Opponent"
                }
                .build(),
        )
    private val nodeRepository =
        FakeNodeRepository().apply {
            setOurNode(ourNode)
            setNodes(listOf(ourNode, opponent))
        }

    private val coordinator =
        ChessGameCoordinator(packetRepository, nodeRepository, radioConfigRepository, sendMessageUseCase)

    @Test
    fun `a Jentastic direct invite sends the compact protocol and starts an inviting game`() = runTest {
        val gameId = coordinator.invite(opponent, "Opponent", ChessDialect.JENTASTIC_V1, ChessTransport.DIRECT)

        val game = coordinator.games.value.getValue(gameId)
        assertEquals(ChessGamePhase.INVITING, game.phase)
        assertEquals(ChessDialect.JENTASTIC_V1, game.dialect)
        assertEquals(6, gameId.length)
        assertEquals("JCHESS/1 $gameId invite dm", sendMessageUseCase.sent.single())
    }

    @Test
    fun `a legacy invite sends CHESS1 and a sixteen character id`() = runTest {
        val gameId = coordinator.invite(opponent, "Opponent", ChessDialect.LEGACY_V1, ChessTransport.DIRECT)

        assertEquals(16, gameId.length)
        assertEquals("CHESS/1|I|$gameId", sendMessageUseCase.sent.single())
    }

    @Test
    fun `a channel invite targets the opponent and uses the Games channel`() = runTest {
        radioConfigRepository.setChannelSet(
            ChannelSet.Builder()
                .also { wb ->
                    wb.settings = listOf(ChannelSettings.Builder().also { it.name = "Games" }.build())
                }
                .build(),
        )
        val gameId = coordinator.invite(opponent, "Opponent", ChessDialect.JENTASTIC_V1, ChessTransport.GAMES_CHANNEL)

        val game = coordinator.games.value.getValue(gameId)
        assertEquals(ChessTransport.GAMES_CHANNEL, game.transport)
        assertEquals(ContactKey.broadcast(0).value, game.contactKey)
        assertEquals(
            "JCHESS/1 $gameId invite channel !00000002",
            sendMessageUseCase.sent.single(),
        )
    }

    @Test
    fun `a channel invite without a Games channel fails`() = runTest {
        val result = runCatching {
            coordinator.invite(opponent, "Opponent", ChessDialect.JENTASTIC_V1, ChessTransport.GAMES_CHANNEL)
        }

        assertTrue(result.isFailure)
    }
}

private class CapturingSendMessageUseCase : SendMessageUseCase {
    val sent = mutableListOf<String>()

    override suspend fun invoke(text: String, contactKey: String, replyId: Int?): SendMessageOutcome {
        sent += text
        return SendMessageOutcome.Queued(1)
    }

    override suspend fun resend(uuid: Long, contactKey: String): SendMessageOutcome = SendMessageOutcome.Queued(1)
}
