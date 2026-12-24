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
package org.meshtastic.feature.node.domain.usecase

import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.everySuspend
import dev.mokkery.matcher.any
import dev.mokkery.mock
import dev.mokkery.verify.VerifyMode
import dev.mokkery.verifySuspend
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.usecase.SendMessageOutcome
import org.meshtastic.core.repository.usecase.SendMessageUseCase
import org.meshtastic.core.testing.FakeUiPrefs
import org.meshtastic.proto.ChannelSet
import org.meshtastic.proto.ChannelSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class SendNexusCommandUseCaseTest {

    private val radioConfigRepository: RadioConfigRepository = mock()
    private val sendMessageUseCase: SendMessageUseCase = mock()
    private val uiPrefs = FakeUiPrefs()
    private val useCase = SendNexusCommandUseCase(radioConfigRepository, sendMessageUseCase, uiPrefs)

    @Test
    fun `prefers Jenny over Nexus`() = runTest {
        val nexus = ChannelSettings.Builder().also { wb -> wb.name = "Nexus" }.build()
        val jenny = ChannelSettings.Builder().also { wb -> wb.name = "Jenny" }.build()
        every { radioConfigRepository.channelSetFlow } returns
            flowOf(ChannelSet.Builder().also { wb -> wb.settings = listOf(nexus, jenny) }.build())
        everySuspend { sendMessageUseCase.invoke(any(), any(), any()) } returns SendMessageOutcome.Queued(1)

        assertEquals(NexusCommandSendResult.SENT, useCase("/nexus-local JC STATUS"))

        verifySuspend { sendMessageUseCase.invoke("/nexus-local JC STATUS", "1^all", null) }
    }

    @Test
    fun `uses the chosen channel and never falls back from it`() = runTest {
        val nexus = ChannelSettings.Builder().also { wb -> wb.name = "Nexus" }.build()
        val ops = ChannelSettings.Builder().also { wb -> wb.name = "Ops" }.build()
        every { radioConfigRepository.channelSetFlow } returns
            flowOf(ChannelSet.Builder().also { wb -> wb.settings = listOf(nexus, ops) }.build())
        everySuspend { sendMessageUseCase.invoke(any(), any(), any()) } returns SendMessageOutcome.Queued(1)

        uiPrefs.setNexusChannelName("ops")
        assertEquals(NexusCommandSendResult.SENT, useCase("/nexus-local INFO"))
        verifySuspend { sendMessageUseCase.invoke("/nexus-local INFO", "1^all", null) }

        uiPrefs.setNexusChannelName("Gone")
        assertEquals(NexusCommandSendResult.CHANNEL_MISSING, useCase("/nexus-local INFO"))
    }

    @Test
    fun `reports a missing Nexus channel without sending`() = runTest {
        every { radioConfigRepository.channelSetFlow } returns
            flowOf(ChannelSet.Builder().also { wb -> wb.settings = emptyList() }.build())

        assertEquals(NexusCommandSendResult.CHANNEL_MISSING, useCase("/nexus-local JC STATUS"))
    }

    @Test
    fun `a password for another node is refused`() = runTest {
        val nexus = ChannelSettings.Builder().also { wb -> wb.name = "Nexus" }.build()
        every { radioConfigRepository.channelSetFlow } returns
            flowOf(ChannelSet.Builder().also { wb -> wb.settings = listOf(nexus) }.build())
        everySuspend { sendMessageUseCase.invoke(any(), any(), any()) } returns SendMessageOutcome.Queued(1)

        assertEquals(NexusCommandSendResult.REFUSED, useCase("/nexus-device !a1b2c3d4 JC ADMIN PW hunter2"))
        assertEquals(NexusCommandSendResult.REFUSED, useCase("/nexus JC ROOM PW hunter2"))
        verifySuspend(VerifyMode.not) { sendMessageUseCase.invoke(any(), any(), any()) }

        assertEquals(NexusCommandSendResult.SENT, useCase("/nexus-local JC ADMIN PW hunter2"))
    }
}
