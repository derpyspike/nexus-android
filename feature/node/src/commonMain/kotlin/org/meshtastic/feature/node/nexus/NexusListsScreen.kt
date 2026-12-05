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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.add
import org.meshtastic.core.resources.nexus_list_allow
import org.meshtastic.core.resources.nexus_list_allow_note
import org.meshtastic.core.resources.nexus_list_block
import org.meshtastic.core.resources.nexus_list_block_note
import org.meshtastic.core.resources.nexus_list_channel_hash
import org.meshtastic.core.resources.nexus_list_empty
import org.meshtastic.core.resources.nexus_list_incomplete
import org.meshtastic.core.resources.nexus_list_relay_byte
import org.meshtastic.core.resources.nexus_list_unread
import org.meshtastic.core.resources.nexus_list_zero_hop
import org.meshtastic.core.resources.nexus_list_zero_hop_note
import org.meshtastic.core.resources.nexus_lists
import org.meshtastic.core.resources.nexus_report_none
import org.meshtastic.core.resources.nexus_slots_used
import org.meshtastic.core.resources.nexus_warn_allow_first
import org.meshtastic.core.resources.nexus_warn_allow_last
import org.meshtastic.core.resources.nexus_warn_block
import org.meshtastic.core.resources.nexus_warn_zero_hop_shared
import org.meshtastic.core.resources.remove
import org.meshtastic.feature.node.model.CHANNEL_LIST_SLOTS
import org.meshtastic.feature.node.model.NexusQuery
import org.meshtastic.feature.node.model.NexusQueryAnswer
import org.meshtastic.feature.node.model.channelListCommand
import org.meshtastic.feature.node.model.newestPerSender
import org.meshtastic.feature.node.model.nexusQueryAnswers
import org.meshtastic.feature.node.model.parseChannelHash
import org.meshtastic.feature.node.model.parseChannelList
import org.meshtastic.feature.node.model.parseRelayByte
import org.meshtastic.feature.node.model.parseZeroHopList
import org.meshtastic.feature.node.model.zeroHopCommand

private const val HEX = 16

private fun hexByte(value: Int): String = value.toString(HEX).uppercase().padStart(2, '0')

/**
 * The lists a Nexus node keeps: the private channels it lets through or blocks, and the relays whose packets keep their
 * hop count. Each list is asked for on its own, and every change goes through the confirmation with what it does to the
 * node's relaying spelled out.
 */
@Composable
fun NexusListsScreen(viewModel: NexusViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    val relayNames by viewModel.relayNames.collectAsStateWithLifecycle()
    val allow =
        remember(exchanges, target) {
            nexusQueryAnswers(exchanges, NexusQuery.CHANNEL_ALLOW, target).newestPerSender()
        }
    val block =
        remember(exchanges, target) {
            nexusQueryAnswers(exchanges, NexusQuery.CHANNEL_BLOCK, target).newestPerSender()
        }
    val zeroHop =
        remember(exchanges, target) { nexusQueryAnswers(exchanges, NexusQuery.ZERO_HOP, target).newestPerSender() }
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }
    val ready = target.isReady

    NexusScaffold(
        title = stringResource(Res.string.nexus_lists),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
            item(key = "allow") {
                ChannelListSection(allow = true, answers = allow, ready = ready, onRequest = viewModel::send) {
                    pending = it
                }
            }
            item(key = "block") {
                ChannelListSection(allow = false, answers = block, ready = ready, onRequest = viewModel::send) {
                    pending = it
                }
            }
            item(key = "zh") {
                ZeroHopSection(
                    answers = zeroHop,
                    relayNames = relayNames,
                    ready = ready,
                    onRequest = viewModel::send,
                    onCommand = { pending = it },
                )
            }
        }
    }
    pending?.let { command ->
        NexusCommandConfirmDialog(
            pending = command,
            target = target,
            nodes = nodes,
            onConfirm = {
                pending = null
                viewModel.send(command.command)
            },
            onDismiss = { pending = null },
        )
    }
}

@Composable
private fun EntryRow(text: String, detail: String?, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            detail?.let { NexusNote(it) }
        }
        TextButton(onClick = onRemove) {
            Text(text = stringResource(Res.string.remove), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun AddRow(label: String, enabled: Boolean, valid: (String) -> Boolean, onAdd: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            label = { Text(label) },
            isError = value.isNotBlank() && !valid(value),
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = { onAdd(value) }, enabled = enabled && valid(value)) {
            Text(stringResource(Res.string.add))
        }
    }
}

@Composable
private fun ChannelListSection(
    allow: Boolean,
    answers: List<NexusQueryAnswer>,
    ready: Boolean,
    onRequest: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val query = if (allow) NexusQuery.CHANNEL_ALLOW else NexusQuery.CHANNEL_BLOCK
    val firstWarning = stringResource(Res.string.nexus_warn_allow_first)
    val lastWarning = stringResource(Res.string.nexus_warn_allow_last)
    val blockWarning = stringResource(Res.string.nexus_warn_block)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NexusSectionHeader(
            title = stringResource(if (allow) Res.string.nexus_list_allow else Res.string.nexus_list_block),
            enabled = ready,
        ) {
            onRequest(query.command)
        }
        NexusNote(stringResource(if (allow) Res.string.nexus_list_allow_note else Res.string.nexus_list_block_note))
        if (answers.isEmpty()) NexusNote(stringResource(Res.string.nexus_report_none))
        answers.forEach { item ->
            val entries = remember(item) { parseChannelList(item.answer.lines, allow) }
            NexusAnswerCard(
                answer = item.answer,
                trailing = stringResource(Res.string.nexus_slots_used, entries?.size ?: 0, CHANNEL_LIST_SLOTS),
            ) {
                when {
                    entries == null -> NexusNote(stringResource(Res.string.nexus_list_unread), error = true)
                    entries.isEmpty() -> NexusNote(stringResource(Res.string.nexus_list_empty))
                }
                entries.orEmpty().forEach { hash ->
                    EntryRow(text = "$hash (0x${hexByte(hash)})", detail = null) {
                        // Taking the last entry off the allow list turns the filter off again: say so.
                        val warning = lastWarning.takeIf { allow && entries.orEmpty().size == 1 }
                        channelListCommand(allow, add = false, hash = hash)?.let {
                            onCommand(NexusPendingCommand(it, listOfNotNull(warning)))
                        }
                    }
                }
            }
        }
        AddRow(
            label = stringResource(Res.string.nexus_list_channel_hash),
            enabled = ready,
            valid = { parseChannelHash(it) != null },
        ) { typed ->
            channelListCommand(allow, add = true, hash = parseChannelHash(typed))?.let {
                onCommand(NexusPendingCommand(it, listOf(if (allow) firstWarning else blockWarning)))
            }
        }
    }
}

@Composable
private fun ZeroHopSection(
    answers: List<NexusQueryAnswer>,
    relayNames: Map<Int, List<String>>,
    ready: Boolean,
    onRequest: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val sharedWarning = stringResource(Res.string.nexus_warn_zero_hop_shared)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NexusSectionHeader(title = stringResource(Res.string.nexus_list_zero_hop), enabled = ready) {
            onRequest(NexusQuery.ZERO_HOP.command)
        }
        NexusNote(stringResource(Res.string.nexus_list_zero_hop_note))
        if (answers.isEmpty()) NexusNote(stringResource(Res.string.nexus_report_none))
        answers.forEach { item ->
            val list = remember(item) { parseZeroHopList(item.answer.lines) }
            NexusAnswerCard(answer = item.answer, trailing = list?.relays?.size?.toString().orEmpty()) {
                when {
                    list == null -> NexusNote(stringResource(Res.string.nexus_list_unread), error = true)
                    !list.complete -> NexusNote(stringResource(Res.string.nexus_list_incomplete), error = true)
                    list.relays.isEmpty() -> NexusNote(stringResource(Res.string.nexus_list_empty))
                }
                list?.relays.orEmpty().forEach { relay ->
                    EntryRow(text = hexByte(relay), detail = relayNames[relay]?.joinToString(", ")) {
                        zeroHopCommand(add = false, relay = relay)?.let { onCommand(NexusPendingCommand(it)) }
                    }
                }
            }
        }
        AddRow(
            label = stringResource(Res.string.nexus_list_relay_byte),
            enabled = ready,
            valid = { parseRelayByte(it) != null },
        ) { value ->
            val relay = parseRelayByte(value)
            // One byte stands for every node whose number ends in it; name them when there are several.
            val sharing = relayNames[relay].orEmpty()
            val warning = "$sharedWarning ${sharing.joinToString(", ")}".takeIf { sharing.size > 1 }
            zeroHopCommand(add = true, relay = relay)?.let {
                onCommand(NexusPendingCommand(it, listOfNotNull(warning)))
            }
        }
    }
}
