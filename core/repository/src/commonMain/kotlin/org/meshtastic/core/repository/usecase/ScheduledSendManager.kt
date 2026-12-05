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

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.meshtastic.core.model.nexus.nexusChannelIndex
import org.meshtastic.core.model.schedule.ScheduledSend
import org.meshtastic.core.model.schedule.ScheduledSendStatus
import org.meshtastic.core.model.schedule.ScheduledSendStep
import org.meshtastic.core.model.schedule.decodeScheduledSends
import org.meshtastic.core.model.schedule.encodeScheduledSends
import org.meshtastic.core.model.schedule.stepAt
import org.meshtastic.core.model.schedule.trimmed
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.UiPrefs

/**
 * Holds texts the user asked to send later and sends each at its time: chat messages to their conversation, Nexus
 * commands on the Nexus channel.
 *
 * It only works while the app's process is alive. A text whose time passed while the app was not running is marked
 * missed and never sent late, because a late command or message may no longer be wanted.
 */
interface ScheduledSendManager {
    /** Pending entries first, soonest on top, then the settled ones, newest first. */
    val items: StateFlow<List<ScheduledSend>>

    /** Holds [text] until [dueAt] (epoch milliseconds). A null [contactKey] makes it a Nexus command. */
    fun schedule(text: String, contactKey: String?, dueAt: Long)

    /** Removes one entry, pending or settled. */
    fun remove(id: Long)

    /** Removes every entry that is no longer pending. */
    fun clearSettled()
}

class ScheduledSendManagerImpl(
    private val uiPrefs: UiPrefs,
    private val sendMessageUseCase: SendMessageUseCase,
    private val radioConfigRepository: RadioConfigRepository,
    private val scope: CoroutineScope,
    private val now: () -> Long,
) : ScheduledSendManager {

    /** Every change reads the stored list and writes it back; the lock keeps two changes from losing one another. */
    private val lock = Mutex()
    private var cache: List<ScheduledSend>? = null

    override val items: StateFlow<List<ScheduledSend>> =
        uiPrefs.scheduledSends
            .map { decodeScheduledSends(it).trimmed() }
            .stateIn(
                scope,
                SharingStarted.Eagerly,
                emptyList(),
            )

    init {
        scope.launch {
            // Wait for the stored value rather than the empty placeholder the prefs start with.
            items.collectLatest { list ->
                val next = list.firstOrNull { it.status == ScheduledSendStatus.PENDING } ?: return@collectLatest
                val wait = next.dueAt - now()
                if (wait > 0) delay(wait)
                // Not cancellable: a change to the list while a text is going out must not leave it pending and sent.
                withContext(NonCancellable) { settle(next.id) }
            }
        }
    }

    override fun schedule(text: String, contactKey: String?, dueAt: Long) {
        val body = text.trim()
        if (body.isEmpty()) return
        change { list ->
            val id = (list.maxOfOrNull { it.id } ?: 0L) + 1
            list + ScheduledSend(id = id, dueAt = dueAt, text = body, contactKey = contactKey, createdAt = now())
        }
    }

    override fun remove(id: Long) = change { list -> list.filterNot { it.id == id } }

    override fun clearSettled() = change { list -> list.filter { it.status == ScheduledSendStatus.PENDING } }

    private fun change(block: (List<ScheduledSend>) -> List<ScheduledSend>) {
        scope.launch { update(block) }
    }

    private suspend fun update(block: (List<ScheduledSend>) -> List<ScheduledSend>) = lock.withLock {
        val current = cache ?: decodeScheduledSends(uiPrefs.scheduledSends.value)
        val changed = block(current).trimmed()
        cache = changed
        uiPrefs.setScheduledSends(encodeScheduledSends(changed))
    }

    private suspend fun settle(id: Long) {
        val entry = items.value.firstOrNull { it.id == id && it.status == ScheduledSendStatus.PENDING } ?: return
        val status =
            when (entry.stepAt(now())) {
                ScheduledSendStep.WAIT -> return
                ScheduledSendStep.MISS -> ScheduledSendStatus.MISSED
                ScheduledSendStep.SEND -> send(entry)
            }
        Logger.i { "Scheduled send $id settled as $status" }
        update { list -> list.map { if (it.id == id) it.copy(status = status) else it } }
    }

    private suspend fun send(entry: ScheduledSend): ScheduledSendStatus {
        val contactKey = entry.contactKey ?: nexusContactKey() ?: return ScheduledSendStatus.REFUSED
        return when (sendMessageUseCase(entry.text, contactKey)) {
            is SendMessageOutcome.Queued -> ScheduledSendStatus.SENT
            SendMessageOutcome.Refused -> ScheduledSendStatus.REFUSED
        }
    }

    private suspend fun nexusContactKey(): String? {
        val settings = radioConfigRepository.channelSetFlow.first().settings
        return nexusChannelIndex(settings, uiPrefs.nexusChannelName.value).takeIf { it >= 0 }?.let { "$it^all" }
    }
}
