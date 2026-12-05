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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.nexus_config_change_off
import org.meshtastic.core.resources.nexus_config_change_on
import org.meshtastic.core.resources.nexus_config_confirm_target
import org.meshtastic.core.resources.nexus_config_confirm_title
import org.meshtastic.core.resources.nexus_config_group_name
import org.meshtastic.core.resources.nexus_config_no_changes
import org.meshtastic.core.resources.nexus_config_not_saved
import org.meshtastic.core.resources.nexus_config_target_broadcast
import org.meshtastic.core.resources.nexus_config_target_group
import org.meshtastic.core.resources.nexus_config_target_local
import org.meshtastic.core.resources.nexus_config_target_node
import org.meshtastic.core.resources.nexus_config_warn_blind
import org.meshtastic.core.resources.nexus_config_warn_many
import org.meshtastic.core.resources.nexus_config_warn_risky
import org.meshtastic.core.resources.nexus_pick_node_heading
import org.meshtastic.core.resources.nexus_pick_node_none
import org.meshtastic.core.resources.send
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.nexusGroupNameOrNull
import org.meshtastic.feature.node.model.nexusMaskChanges

private fun nodeLabel(num: Int, nodes: List<Node>): String {
    val id = NodeAddress.numToDefaultId(num)
    return nodes.firstOrNull { it.num == num }?.let { "${it.effectiveLongName} $id" } ?: id
}

@Composable
internal fun targetLabel(target: NexusTarget, nodes: List<Node>): String = when (target) {
    NexusTarget.Local -> stringResource(Res.string.nexus_config_target_local)
    is NexusTarget.Device -> nodeLabel(target.num, nodes)
    is NexusTarget.Group -> "${stringResource(Res.string.nexus_config_target_group)} ${target.name}"
    NexusTarget.Broadcast -> stringResource(Res.string.nexus_config_target_broadcast)
}

/** Chooses who the commands go to: the connected radio, one node, a named group, or every node that hears them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NexusTargetPicker(
    target: NexusTarget,
    nodes: List<Node>,
    onTarget: (NexusTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    var groupName by rememberSaveable { mutableStateOf((target as? NexusTarget.Group)?.name.orEmpty()) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = target == NexusTarget.Local,
                onClick = { onTarget(NexusTarget.Local) },
                label = { Text(stringResource(Res.string.nexus_config_target_local)) },
            )
            NodeTargetChip(target = target, nodes = nodes, onTarget = onTarget)
            FilterChip(
                selected = target is NexusTarget.Group,
                onClick = { onTarget(NexusTarget.Group(nexusGroupNameOrNull(groupName).orEmpty())) },
                label = { Text(stringResource(Res.string.nexus_config_target_group)) },
            )
            FilterChip(
                selected = target == NexusTarget.Broadcast,
                onClick = { onTarget(NexusTarget.Broadcast) },
                label = { Text(stringResource(Res.string.nexus_config_target_broadcast)) },
            )
        }
        if (target is NexusTarget.Group) {
            OutlinedTextField(
                value = groupName,
                onValueChange = {
                    groupName = it
                    onTarget(NexusTarget.Group(nexusGroupNameOrNull(it).orEmpty()))
                },
                isError = nexusGroupNameOrNull(groupName) == null,
                label = { Text(stringResource(Res.string.nexus_config_group_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NodeTargetChip(target: NexusTarget, nodes: List<Node>, onTarget: (NexusTarget) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = target is NexusTarget.Device,
            onClick = { open = true },
            label = {
                Text(
                    text =
                    if (target is NexusTarget.Device) {
                        nodeLabel(target.num, nodes)
                    } else {
                        stringResource(Res.string.nexus_config_target_node)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // Only nodes heard on the Nexus channel are offered: the whole mesh is far too long to find a node in.
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (nodes.isEmpty()) {
                                Res.string.nexus_pick_node_none
                            } else {
                                Res.string.nexus_pick_node_heading
                            },
                        ),
                    )
                },
                enabled = false,
                onClick = {},
            )
            nodes.forEach { node ->
                DropdownMenuItem(
                    text = { Text(nodeLabel(node.num, nodes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        open = false
                        onTarget(NexusTarget.Device(node.num))
                    },
                )
            }
        }
    }
}

/**
 * The last stop before a write: who gets it, the exact command, which bits change, and in red whatever could go wrong
 * (losing access to a node, overwriting many nodes at once, or writing without having read the mask first).
 */
@Composable
internal fun NexusConfirmDialog(
    state: NexusConfigUiState,
    nodes: List<Node>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val draft = state.draft ?: return
    val command = state.writeCommand ?: return
    val changes = nexusMaskChanges(state.kind, state.base, draft)
    val turnedOn = changes.filter { it.enabled }
    val turnedOff = changes.filterNot { it.enabled }
    val risky = turnedOn.filter { it.bit.risky }
    val many = state.target is NexusTarget.Group || state.target == NexusTarget.Broadcast
    val warnings =
        listOfNotNull(
            risky
                .takeIf { it.isNotEmpty() }
                ?.let { stringResource(Res.string.nexus_config_warn_risky, it.joinToString(", ") { c -> c.bit.name }) },
            stringResource(Res.string.nexus_config_warn_many).takeIf { many },
            stringResource(Res.string.nexus_config_warn_blind).takeIf { state.base == null },
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.nexus_config_confirm_title)) },
        text = {
            SelectionContainer {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(Res.string.nexus_config_confirm_target, targetLabel(state.target, nodes)))
                    Text(text = command, fontFamily = FontFamily.Monospace)
                    if (changes.isEmpty()) Text(stringResource(Res.string.nexus_config_no_changes))
                    if (turnedOn.isNotEmpty()) {
                        Text(
                            stringResource(
                                Res.string.nexus_config_change_on,
                                turnedOn.joinToString(", ") { it.bit.name },
                            ),
                        )
                    }
                    if (turnedOff.isNotEmpty()) {
                        Text(
                            stringResource(
                                Res.string.nexus_config_change_off,
                                turnedOff.joinToString(", ") { it.bit.name },
                            ),
                        )
                    }
                    warnings.forEach { Text(text = it, color = MaterialTheme.colorScheme.error) }
                    Text(
                        text = stringResource(Res.string.nexus_config_not_saved),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(Res.string.send),
                    color =
                    if (warnings.isEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
