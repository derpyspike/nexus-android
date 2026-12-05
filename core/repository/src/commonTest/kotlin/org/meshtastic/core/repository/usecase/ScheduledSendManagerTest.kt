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
package org.meshtastic.core.repository.usecase

import dev.mokkery.answering.returns
import dev.mokkery.every
import dev.mokkery.mock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.meshtastic.core.model.schedule.SCHEDULED_SEND_GRACE_MS
import org.meshtastic.core.model.schedule.ScheduledSend
import org.meshtastic.core.model.schedule.ScheduledSendStatus
import org.meshtastic.core.model.schedule.encodeScheduledSends
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.testing.FakeUiPrefs
import org.meshtastic.proto.ChannelSet
import org.meshtastic.proto.ChannelSettings
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ScheduledSendManagerTest {
    private class RecordingSend(var outcome: SendMessageOutcome = SendMessageOutcome.Queued(1)) : SendMessageUseCase {
        val sent = mutableListOf<Pair<String, String>>()

        override suspend fun invoke(text: String, contactKey: String, replyId: Int?): SendMessageOutcome {
            sent += text to contactKey
            return outcome
        }

        override suspend fun resend(uuid: Long, contactKey: String): SendMessageOutcome = outcome
    }

    private val uiPrefs = FakeUiPrefs()
    private val send = RecordingSend()
    private val radioConfigRepository: RadioConfigRepository = mock()

    private fun TestScope.manager() =
        ScheduledSendManagerImpl(uiPrefs, send, radioConfigRepository, backgroundScope) { testScheduler.currentTime }

    private fun channels(vararg names: String) {
        val settings = names.map { name -> ChannelSettings.Builder().also { it.name = name }.build() }
        every { radioConfigRepository.channelSetFlow } returns
            flowOf(ChannelSet.Builder().also { it.settings = settings }.build())
    }

    @Test
    fun `a message goes to its conversation at its time and not before`() = runTest {
        val manager = manager()
        manager.schedule("hello", "0^all", dueAt = 60_000)
        advanceTimeBy(59_000)
        assertEquals(emptyList(), send.sent)
        assertEquals(ScheduledSendStatus.PENDING, manager.items.value.single().status)

        advanceTimeBy(2_000)
        assertEquals(listOf("hello" to "0^all"), send.sent)
        assertEquals(ScheduledSendStatus.SENT, manager.items.value.single().status)
    }

    @Test
    fun `entries go out in time order whatever order they were added in`() = runTest {
        val manager = manager()
        manager.schedule("second", "0^all", dueAt = 20_000)
        manager.schedule("first", "0^all", dueAt = 10_000)
        advanceTimeBy(30_000)
        assertEquals(listOf("first", "second"), send.sent.map { it.first })
    }

    @Test
    fun `a command goes out on the Nexus channel as it is at that moment`() = runTest {
        channels("LongFast", "Jenny")
        val manager = manager()
        manager.schedule("/nexus VERSION", null, dueAt = 1_000)
        advanceTimeBy(2_000)
        assertEquals(listOf("/nexus VERSION" to "1^all"), send.sent)
    }

    @Test
    fun `a command is refused when there is no Nexus channel`() = runTest {
        channels("LongFast")
        val manager = manager()
        manager.schedule("/nexus VERSION", null, dueAt = 1_000)
        advanceTimeBy(2_000)
        assertEquals(emptyList(), send.sent)
        assertEquals(ScheduledSendStatus.REFUSED, manager.items.value.single().status)
    }

    @Test
    fun `an entry whose time passed while the app was closed is missed and not sent late`() = runTest {
        uiPrefs.setScheduledSends(
            encodeScheduledSends(listOf(ScheduledSend(1, dueAt = 1_000, text = "old", contactKey = "0^all"))),
        )
        advanceTimeBy(1_000 + SCHEDULED_SEND_GRACE_MS + 1)
        val manager = manager()
        runCurrent()
        assertEquals(emptyList(), send.sent)
        assertEquals(ScheduledSendStatus.MISSED, manager.items.value.single().status)
    }

    @Test
    fun `a removed entry is never sent`() = runTest {
        val manager = manager()
        manager.schedule("hello", "0^all", dueAt = 60_000)
        runCurrent()
        manager.remove(manager.items.value.single().id)
        advanceTimeBy(120_000)
        assertEquals(emptyList(), send.sent)
        assertEquals(emptyList(), manager.items.value)
    }

    @Test
    fun `clearing keeps what is still waiting`() = runTest {
        val manager = manager()
        manager.schedule("now", "0^all", dueAt = 1_000)
        manager.schedule("later", "0^all", dueAt = 900_000)
        advanceTimeBy(2_000)
        manager.clearSettled()
        runCurrent()
        assertEquals(listOf("later"), manager.items.value.map { it.text })
    }
}
