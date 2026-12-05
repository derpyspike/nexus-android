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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.add
import org.meshtastic.core.resources.nexus_group_name
import org.meshtastic.core.resources.nexus_groups
import org.meshtastic.core.resources.nexus_groups_members
import org.meshtastic.core.resources.nexus_groups_note
import org.meshtastic.core.resources.nexus_list_empty
import org.meshtastic.core.resources.nexus_list_unread
import org.meshtastic.core.resources.nexus_report_none
import org.meshtastic.core.resources.nexus_slots_used
import org.meshtastic.core.resources.nexus_warn_group_remove_self
import org.meshtastic.core.resources.remove
import org.meshtastic.feature.node.model.GROUP_SLOTS
import org.meshtastic.feature.node.model.NexusGroupMembers
import org.meshtastic.feature.node.model.NexusQuery
import org.meshtastic.feature.node.model.NexusQueryAnswer
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.groupCommand
import org.meshtastic.feature.node.model.newestPerSender
import org.meshtastic.feature.node.model.nexusGroupMembers
import org.meshtastic.feature.node.model.nexusQueryAnswers
import org.meshtastic.feature.node.model.parseGroups

/**
 * Which node answers to which group name. "Who is in which group" reads every group answer in the log, whatever the
 * request was aimed at; the cards below are the answers to requests aimed at the chosen target.
 */
@Composable
fun NexusGroupsScreen(viewModel: NexusViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    val members = remember(exchanges) { nexusGroupMembers(nexusQueryAnswers(exchanges, NexusQuery.GROUPS)) }
    val answers =
        remember(exchanges, target) { nexusQueryAnswers(exchanges, NexusQuery.GROUPS, target).newestPerSender() }
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }
    val selfWarning = stringResource(Res.string.nexus_warn_group_remove_self)
    val addressed = (target as? NexusTarget.Group)?.name

    NexusScaffold(
        title = stringResource(Res.string.nexus_groups),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
            item(key = "header") {
                NexusSectionHeader(title = stringResource(Res.string.nexus_groups), enabled = target.isReady) {
                    viewModel.send(NexusQuery.GROUPS.command)
                }
            }
            item(key = "note") { NexusNote(stringResource(Res.string.nexus_groups_note)) }
            if (members.isNotEmpty()) item(key = "members") { MembersCard(members) }
            if (answers.isEmpty()) item(key = "none") { NexusNote(stringResource(Res.string.nexus_report_none)) }
            items(answers, key = { it.answer.senderNum }) { item ->
                GroupCard(item) { name ->
                    // Removing the very group the command is addressed to works once, then nobody answers to it.
                    val warning = selfWarning.takeIf { addressed.equals(name, ignoreCase = true) }
                    groupCommand(add = false, name = name)?.let {
                        pending = NexusPendingCommand(it, listOfNotNull(warning))
                    }
                }
            }
            item(key = "add") {
                AddGroup(enabled = target.isReady) { name ->
                    groupCommand(add = true, name = name)?.let { pending = NexusPendingCommand(it) }
                }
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
private fun MembersCard(members: List<NexusGroupMembers>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = stringResource(Res.string.nexus_groups_members), style = MaterialTheme.typography.titleSmall)
            members.forEach { group ->
                Text(text = group.group, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                NexusNote(group.members.joinToString(", "))
            }
        }
    }
}

@Composable
private fun GroupCard(item: NexusQueryAnswer, onRemove: (String) -> Unit) {
    val groups = remember(item) { parseGroups(item.answer.lines) }
    NexusAnswerCard(
        answer = item.answer,
        trailing = stringResource(Res.string.nexus_slots_used, groups?.size ?: 0, GROUP_SLOTS),
    ) {
        when {
            groups == null -> NexusNote(stringResource(Res.string.nexus_list_unread), error = true)
            groups.isEmpty() -> NexusNote(stringResource(Res.string.nexus_list_empty))
        }
        groups.orEmpty().forEach { name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                )
                TextButton(onClick = { onRemove(name) }) {
                    Text(text = stringResource(Res.string.remove), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun AddGroup(enabled: Boolean, onAdd: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val valid = groupCommand(add = true, name = name) != null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(Res.string.nexus_group_name)) },
            isError = name.isNotBlank() && !valid,
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = { onAdd(name) }, enabled = enabled && valid) { Text(stringResource(Res.string.add)) }
    }
}
