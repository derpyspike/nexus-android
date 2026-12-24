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
package org.meshtastic.feature.node.nexus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.model.nexus.nexusSecretCommand
import org.meshtastic.core.model.schedule.ScheduledSend
import org.meshtastic.core.repository.FileService
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.core.repository.usecase.ScheduledSendManager
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.UiText
import org.meshtastic.core.resources.nexus_channel_missing
import org.meshtastic.core.resources.nexus_command_refused
import org.meshtastic.core.resources.nexus_command_sent
import org.meshtastic.core.resources.nexus_report_save_failed
import org.meshtastic.core.resources.nexus_report_saved
import org.meshtastic.core.resources.nexus_secret_local_only
import org.meshtastic.core.resources.nexus_secret_not_stored
import org.meshtastic.core.ui.util.SnackbarManager
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.domain.usecase.NexusCommandSendResult
import org.meshtastic.feature.node.domain.usecase.ObserveNexusExchangesUseCase
import org.meshtastic.feature.node.domain.usecase.SendNexusCommandUseCase
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.dispatchPrefix

/** A channel of the connected radio, as the screens that pick one need it. */
data class NexusChannelOption(val index: Int, val name: String)

/**
 * What the Nexus screens share: who commands go to, the commands sent with their replies, and the sending itself. It
 * only ever sends text on the Nexus channel; everything shown comes from reading that channel's conversation.
 */
@Suppress("LongParameterList")
@KoinViewModel
class NexusViewModel(
    private val sendNexusCommandUseCase: SendNexusCommandUseCase,
    observeNexusExchanges: ObserveNexusExchangesUseCase,
    nodeRepository: NodeRepository,
    radioConfigRepository: RadioConfigRepository,
    private val fileService: FileService,
    private val snackbarManager: SnackbarManager,
    private val uiPrefs: UiPrefs,
    private val scheduledSendManager: ScheduledSendManager,
    /** The node to aim at on arrival, or 0 for the connected radio. */
    @InjectedParam initialNode: Int,
    private val resolveUiText: suspend (UiText) -> String = { it.resolve() },
) : ViewModel() {

    private val _target =
        MutableStateFlow<NexusTarget>(if (initialNode == 0) NexusTarget.Local else NexusTarget.Device(initialNode))
    val target: StateFlow<NexusTarget> = _target.asStateFlow()

    val exchanges: StateFlow<List<NexusExchange>> =
        observeNexusExchanges().stateInWhileSubscribed(initialValue = emptyList())

    /** The radio's named channels. */
    val channels: StateFlow<List<NexusChannelOption>> =
        radioConfigRepository.channelSetFlow
            .map { set ->
                set.settings.mapIndexedNotNull { index, channel ->
                    channel.name.trim().takeIf { it.isNotEmpty() }?.let { NexusChannelOption(index, it) }
                }
            }
            .stateInWhileSubscribed(initialValue = emptyList())

    /** The name of the channel commands go out on, or null when the radio has no Nexus channel. */
    val channelName: StateFlow<String?> =
        combine(observeNexusExchanges.channelIndex(), radioConfigRepository.channelSetFlow) { index, set ->
            set.settings.getOrNull(index)?.name?.trim()
        }
            .stateInWhileSubscribed(initialValue = null)

    /** Nodes to aim at: those that sent a message on the Nexus channel, most recent first. */
    val nodes: StateFlow<List<Node>> =
        observeNexusExchanges.senders().stateInWhileSubscribed(initialValue = emptyList())

    /** For each relay byte, the names of the known nodes whose number ends in it. */
    val relayNames: StateFlow<Map<Int, List<String>>> =
        nodeRepository.nodeDBbyNum
            .map { all ->
                all.values.groupBy(
                    { it.num and RELAY_BYTE_MASK },
                    { it.user.short_name.ifBlank { it.effectiveLongName } },
                )
            }
            .stateInWhileSubscribed(initialValue = emptyMap())

    /** Every known node by number, for naming the entries of a list and for what this radio itself keeps. */
    val allNodes: StateFlow<Map<Int, Node>> = nodeRepository.nodeDBbyNum

    /** The connected radio's own number, or null before it is known. */
    val ourNodeNum: StateFlow<Int?> =
        nodeRepository.ourNodeInfo.map { it?.num }.stateInWhileSubscribed(initialValue = null)

    fun setTarget(target: NexusTarget) {
        _target.value = target
    }

    /** Commands typed on the Nexus tab, newest first. */
    val history: StateFlow<List<String>> = uiPrefs.nexusCommandHistory

    /** Commands the user starred. */
    val favourites: StateFlow<List<String>> = uiPrefs.nexusFavouriteCommands

    /** Stars [command], unless it holds a password: starred commands are stored as they are. */
    fun setFavourite(command: String, favourite: Boolean) {
        if (favourite && holdsPassword(command)) {
            viewModelScope.launch { notify(Res.string.nexus_secret_not_stored) }
        } else {
            uiPrefs.setNexusFavouriteCommand(command, favourite)
        }
    }

    private fun holdsPassword(command: String) = nexusSecretCommand("/nexus $command") != null

    /** Texts held for sending later, messages and commands alike. */
    val scheduled: StateFlow<List<ScheduledSend>> = scheduledSendManager.items

    /**
     * Sends a command the user typed, and remembers it. One with a password is not remembered, nor sent over the mesh.
     */
    fun sendTyped(command: String) {
        val secret = holdsPassword(command)
        if (secret && _target.value != NexusTarget.Local) {
            viewModelScope.launch { notify(Res.string.nexus_secret_local_only) }
            return
        }
        if (!secret) uiPrefs.addNexusCommandHistory(command)
        send(command)
    }

    /** Holds [command] for the chosen target until [dueAt] (epoch milliseconds). One with a password is not held. */
    fun sendLater(command: String, dueAt: Long) {
        if (holdsPassword(command)) {
            viewModelScope.launch { notify(Res.string.nexus_secret_not_stored) }
            return
        }
        uiPrefs.addNexusCommandHistory(command)
        scheduledSendManager.schedule("${_target.value.dispatchPrefix()} ${command.trim()}", null, dueAt)
    }

    fun removeScheduled(id: Long) = scheduledSendManager.remove(id)

    fun clearSettledScheduled() = scheduledSendManager.clearSettled()

    /** Sends [command] to the chosen target. */
    fun send(command: String) = sendLine("${_target.value.dispatchPrefix()} ${command.trim()}")

    private fun sendLine(line: String) {
        viewModelScope.launch {
            val text =
                when (sendNexusCommandUseCase(line)) {
                    NexusCommandSendResult.SENT -> Res.string.nexus_command_sent
                    NexusCommandSendResult.REFUSED -> Res.string.nexus_command_refused
                    NexusCommandSendResult.CHANNEL_MISSING -> Res.string.nexus_channel_missing
                }
            notify(text)
        }
    }

    /** Writes [text] to the file the user picked. */
    fun saveText(uri: CommonUri, text: String) {
        viewModelScope.launch {
            val saved = fileService.write(uri) { sink -> sink.writeUtf8(text) }
            notify(if (saved) Res.string.nexus_report_saved else Res.string.nexus_report_save_failed)
        }
    }

    private suspend fun notify(text: StringResource) =
        snackbarManager.showSnackbar(resolveUiText(UiText.Resource(text)))

    private companion object {
        const val RELAY_BYTE_MASK = 0xFF
    }
}
