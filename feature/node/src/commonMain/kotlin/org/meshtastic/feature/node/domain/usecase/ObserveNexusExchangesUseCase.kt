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

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Single
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.nexus.nexusChannelIndex
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.PacketRepository
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.buildNexusExchanges
import org.meshtastic.feature.node.model.nexusChannelSenders

/**
 * The Nexus commands sent on the Nexus channel with their replies, newest first.
 *
 * This only reads the channel's conversation: every command and reply stays in the message log exactly as it arrived.
 */
@Single
open class ObserveNexusExchangesUseCase(
    private val radioConfigRepository: RadioConfigRepository,
    private val packetRepository: PacketRepository,
    private val nodeRepository: NodeRepository,
    private val uiPrefs: UiPrefs,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    open operator fun invoke(): Flow<List<NexusExchange>> = channelIndex().flatMapLatest { channelIndex ->
        if (channelIndex < 0) {
            flowOf(emptyList())
        } else {
            packetRepository
                .getMessagesFrom(
                    contact = "$channelIndex^all",
                    limit = RECENT_MESSAGES,
                    getNode = { userId -> nodeRepository.getNode(userId.orEmpty()) },
                )
                .map(::buildNexusExchanges)
        }
    }

    /**
     * The nodes that sent a message on the Nexus channel, most recent first, read from a longer stretch of the
     * conversation than the exchanges so that a node which spoke a while ago is still offered.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    open fun senders(): Flow<List<Node>> = channelIndex().flatMapLatest { channelIndex ->
        if (channelIndex < 0) {
            flowOf(emptyList())
        } else {
            combine(
                packetRepository.getMessagesFrom(
                    contact = "$channelIndex^all",
                    limit = SENDER_MESSAGES,
                    getNode = { userId -> nodeRepository.getNode(userId.orEmpty()) },
                ),
                nodeRepository.ourNodeInfo.map { it?.num }.distinctUntilChanged(),
            ) { messages, ourNodeNum ->
                nexusChannelSenders(messages, ourNodeNum)
            }
        }
    }

    /** The index of the channel Nexus commands use on the connected radio, or -1 when it has none. */
    open fun channelIndex(): Flow<Int> =
        combine(radioConfigRepository.channelSetFlow, uiPrefs.nexusChannelName) { channels, preferred ->
            nexusChannelIndex(channels.settings, preferred)
        }
            .distinctUntilChanged()

    private companion object {
        /** Enough of the conversation for a useful history without re-reading it all on every new message. */
        const val RECENT_MESSAGES = 300

        /** How far back the list of nodes that spoke on the channel looks. */
        const val SENDER_MESSAGES = 3000
    }
}
