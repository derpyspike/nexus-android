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

import kotlinx.coroutines.flow.first
import org.koin.core.annotation.Single
import org.meshtastic.core.model.nexus.nexusChannelIndex
import org.meshtastic.core.model.nexus.nexusSecretCommand
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.core.repository.usecase.SendMessageOutcome
import org.meshtastic.core.repository.usecase.SendMessageUseCase

/** Result of asking the radio to handle a Nexus/JenCore text command. */
enum class NexusCommandSendResult {
    SENT,
    REFUSED,
    CHANNEL_MISSING,
}

/**
 * Sends a Nexus command as a broadcast on the Nexus channel: the one chosen in the settings, or without a choice the
 * first channel named "Jenny", or "Nexus" when no Jenny channel exists.
 *
 * Nexus and JenCore both consume these as text commands. The same channel selection is shared by the node-detail
 * shortcuts and the JenCore screen so the two can never disagree about where a command goes.
 *
 * A command that sets a password is refused for any target but the connected radio: it would cross the mesh.
 */
@Single
open class SendNexusCommandUseCase(
    private val radioConfigRepository: RadioConfigRepository,
    private val sendMessageUseCase: SendMessageUseCase,
    private val uiPrefs: UiPrefs,
) {
    open suspend operator fun invoke(command: String): NexusCommandSendResult {
        val settings = radioConfigRepository.channelSetFlow.first().settings
        val channelIndex = nexusChannelIndex(settings, uiPrefs.nexusChannelName.value)
        return when {
            nexusSecretCommand(command)?.local == false -> NexusCommandSendResult.REFUSED
            channelIndex < 0 -> NexusCommandSendResult.CHANNEL_MISSING
            sendMessageUseCase(command, "$channelIndex^all") is SendMessageOutcome.Queued -> NexusCommandSendResult.SENT
            else -> NexusCommandSendResult.REFUSED
        }
    }
}
