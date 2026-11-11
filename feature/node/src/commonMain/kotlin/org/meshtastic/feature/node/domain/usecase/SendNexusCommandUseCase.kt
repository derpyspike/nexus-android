/*
 * Copyright (c) 2026 Meshtastic LLC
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

import kotlinx.coroutines.flow.first
import org.koin.core.annotation.Single
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.usecase.SendMessageOutcome
import org.meshtastic.core.repository.usecase.SendMessageUseCase

/** Result of asking the radio to handle a Nexus/JenCore text command. */
enum class NexusCommandSendResult {
    SENT,
    REFUSED,
    CHANNEL_MISSING,
}

/**
 * Sends a Nexus command as a broadcast on the first channel named "Jenny", or "Nexus" when no Jenny channel exists.
 *
 * Nexus and JenCore both consume these as text commands. The same channel selection is shared by the node-detail
 * shortcuts and the JenCore screen so the two can never disagree about where a command goes.
 */
@Single
open class SendNexusCommandUseCase(
    private val radioConfigRepository: RadioConfigRepository,
    private val sendMessageUseCase: SendMessageUseCase,
) {
    open suspend operator fun invoke(command: String): NexusCommandSendResult {
        val settings = radioConfigRepository.channelSetFlow.first().settings
        val channelIndex =
            settings.indexOfFirst { it.name.trim().equals(NEXUS_CHANNEL_JENNY, ignoreCase = true) }.takeIf { it >= 0 }
                ?: settings.indexOfFirst { it.name.trim().equals(NEXUS_CHANNEL_NEXUS, ignoreCase = true) }
        if (channelIndex < 0) return NexusCommandSendResult.CHANNEL_MISSING
        return when (sendMessageUseCase(command, "$channelIndex^all")) {
            is SendMessageOutcome.Queued -> NexusCommandSendResult.SENT
            SendMessageOutcome.Refused -> NexusCommandSendResult.REFUSED
        }
    }

    private companion object {
        const val NEXUS_CHANNEL_JENNY = "Jenny"
        const val NEXUS_CHANNEL_NEXUS = "Nexus"
    }
}
