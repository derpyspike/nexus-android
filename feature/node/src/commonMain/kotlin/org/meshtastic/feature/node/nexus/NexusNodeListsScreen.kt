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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.add
import org.meshtastic.core.resources.nexus_list_empty
import org.meshtastic.core.resources.nexus_node_list_favourites
import org.meshtastic.core.resources.nexus_node_list_favourites_note
import org.meshtastic.core.resources.nexus_node_list_ignored
import org.meshtastic.core.resources.nexus_node_list_ignored_note
import org.meshtastic.core.resources.nexus_node_list_incomplete
import org.meshtastic.core.resources.nexus_node_list_nexus_ignore
import org.meshtastic.core.resources.nexus_node_list_nexus_ignore_note
import org.meshtastic.core.resources.nexus_node_list_no_first_page
import org.meshtastic.core.resources.nexus_node_list_node_id
import org.meshtastic.core.resources.nexus_node_list_one_at_a_time
import org.meshtastic.core.resources.nexus_node_list_radio
import org.meshtastic.core.resources.nexus_node_list_radio_note
import org.meshtastic.core.resources.nexus_node_lists
import org.meshtastic.core.resources.nexus_report_none
import org.meshtastic.core.resources.nexus_warn_ignore
import org.meshtastic.core.resources.nexus_warn_ignore_self
import org.meshtastic.core.resources.remove
import org.meshtastic.feature.node.model.NexusNodeEntry
import org.meshtastic.feature.node.model.NexusNodeListKind
import org.meshtastic.feature.node.model.NexusQueryAnswer
import org.meshtastic.feature.node.model.newestPerSender
import org.meshtastic.feature.node.model.nexusQueryAnswers
import org.meshtastic.feature.node.model.nodeListCommand
import org.meshtastic.feature.node.model.parseNodeId
import org.meshtastic.feature.node.model.parseNodeList
import org.meshtastic.feature.node.model.searchNodes

private val NexusNodeListKind.titleRes: StringResource
    get() =
        when (this) {
            NexusNodeListKind.FAVOURITES -> Res.string.nexus_node_list_favourites
            NexusNodeListKind.IGNORED -> Res.string.nexus_node_list_ignored
            NexusNodeListKind.NEXUS_IGNORE -> Res.string.nexus_node_list_nexus_ignore
        }

private val NexusNodeListKind.noteRes: StringResource
    get() =
        when (this) {
            NexusNodeListKind.FAVOURITES -> Res.string.nexus_node_list_favourites_note
            NexusNodeListKind.IGNORED -> Res.string.nexus_node_list_ignored_note
            NexusNodeListKind.NEXUS_IGNORE -> Res.string.nexus_node_list_nexus_ignore_note
        }

/** What the sections need to name a node and to warn about one. */
private class NodeBook(val nodes: Map<Int, Node>, val ourNodeNum: Int?) {
    /** The app's own name for the node when it knows it, else the name the answering node printed, with the id. */
    fun label(entry: NexusNodeEntry): String {
        val name = nodes[entry.num]?.effectiveLongName ?: entry.name
        return listOf(name, NodeAddress.numToDefaultId(entry.num)).filter { it.isNotBlank() }.joinToString(" ")
    }
}

/**
 * The nodes a Nexus node favours and ignores: its favourites, its stock ignore list and Nexus's own ignore list. On
 * top, without asking anything, what the connected radio keeps according to the app's node list. Each list is asked for
 * on its own, and every change goes through the confirmation, with a red warning before a node is told to ignore.
 */
@Composable
fun NexusNodeListsScreen(viewModel: NexusViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val allNodes by viewModel.allNodes.collectAsStateWithLifecycle()
    val ourNodeNum by viewModel.ourNodeNum.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    val book = remember(allNodes, ourNodeNum) { NodeBook(allNodes, ourNodeNum) }
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }

    NexusScaffold(
        title = stringResource(Res.string.nexus_node_lists),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "radio") { RadioListsCard(allNodes.values, ourNodeNum) }
            item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
            item(key = "one") { NexusNote(stringResource(Res.string.nexus_node_list_one_at_a_time)) }
            items(NexusNodeListKind.entries, key = { it.name }) { kind ->
                val answers =
                    remember(exchanges, target, kind) {
                        nexusQueryAnswers(exchanges, kind.query, target).newestPerSender()
                    }
                NodeListSection(
                    kind = kind,
                    answers = answers,
                    book = book,
                    ready = target.isReady,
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

/** What the connected radio keeps, as the app's node list has it. Nothing is asked for this. */
@Composable
private fun RadioListsCard(nodes: Collection<Node>, ourNodeNum: Int?) {
    val others = nodes.filter { it.num != ourNodeNum }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = stringResource(Res.string.nexus_node_list_radio), style = MaterialTheme.typography.titleSmall)
            NexusNote(stringResource(Res.string.nexus_node_list_radio_note))
            RadioList(Res.string.nexus_node_list_favourites, others.filter { it.isFavorite })
            RadioList(Res.string.nexus_node_list_ignored, others.filter { it.isIgnored })
        }
    }
}

@Composable
private fun RadioList(title: StringResource, nodes: List<Node>) {
    Text(text = "${stringResource(title)} · ${nodes.size}", style = MaterialTheme.typography.labelLarge)
    if (nodes.isEmpty()) {
        NexusNote(stringResource(Res.string.nexus_list_empty))
    } else {
        nodes
            .sortedByDescending { it.lastHeard }
            .forEach { node ->
                Text(
                    text = "${node.effectiveLongName} ${NodeAddress.numToDefaultId(node.num)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
    }
}

@Composable
private fun NodeListSection(
    kind: NexusNodeListKind,
    answers: List<NexusQueryAnswer>,
    book: NodeBook,
    ready: Boolean,
    onRequest: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val ignoreWarning = stringResource(Res.string.nexus_warn_ignore)
    val selfWarning = stringResource(Res.string.nexus_warn_ignore_self)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NexusSectionHeader(title = stringResource(kind.titleRes), enabled = ready) { onRequest(kind.query.command) }
        NexusNote(stringResource(kind.noteRes))
        if (answers.isEmpty()) NexusNote(stringResource(Res.string.nexus_report_none))
        answers.forEach { item ->
            val list = remember(item, kind) { parseNodeList(kind, item.answer) }
            NexusAnswerCard(answer = item.answer, trailing = list.entries.size.toString()) {
                when {
                    !list.started -> NexusNote(stringResource(Res.string.nexus_node_list_no_first_page), error = true)
                    !list.complete -> NexusNote(stringResource(Res.string.nexus_node_list_incomplete), error = true)
                    list.entries.isEmpty() -> NexusNote(stringResource(Res.string.nexus_list_empty))
                }
                list.entries.forEach { entry ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = book.label(entry),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(
                            onClick = {
                                nodeListCommand(kind, add = false, num = entry.num)?.let {
                                    onCommand(NexusPendingCommand(it))
                                }
                            },
                        ) {
                            Text(text = stringResource(Res.string.remove), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        AddNodeRow(allNodes = book.nodes.values, enabled = ready) { num ->
            // Telling a node to ignore someone cuts that someone off; telling it to ignore this radio cuts us off.
            val warnings =
                when {
                    kind == NexusNodeListKind.FAVOURITES -> emptyList()
                    num == book.ourNodeNum -> listOf(selfWarning)
                    else -> listOf(ignoreWarning)
                }
            nodeListCommand(kind, add = true, num = num)?.let { onCommand(NexusPendingCommand(it, warnings)) }
        }
    }
}

/**
 * A node to add, by id or by name. Any node of the mesh can be favoured or ignored, not only Nexus nodes, so typing two
 * letters or more searches the app's whole node list; picking a match fills in its id.
 */
@Composable
private fun AddNodeRow(allNodes: Collection<Node>, enabled: Boolean, onAdd: (Int) -> Unit) {
    var value by rememberSaveable { mutableStateOf("") }
    val num = parseNodeId(value)
    val matches = remember(value, allNodes) { if (num == null) searchNodes(allNodes, value) else emptyList() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(stringResource(Res.string.nexus_node_list_node_id)) },
                isError = value.length >= 2 && num == null && matches.isEmpty(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { num?.let(onAdd) }, enabled = enabled && num != null) {
                Text(stringResource(Res.string.add))
            }
        }
        matches.forEach { node ->
            TextButton(onClick = { value = NodeAddress.numToDefaultId(node.num) }) {
                Text(
                    text = "${node.effectiveLongName} ${NodeAddress.numToDefaultId(node.num)}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
