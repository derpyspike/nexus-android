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
package org.meshtastic.feature.node.wardrive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.walk_test
import org.meshtastic.core.resources.walk_test_explainer
import org.meshtastic.core.resources.walk_test_interval
import org.meshtastic.core.resources.walk_test_needs_session
import org.meshtastic.core.resources.walk_test_pick_node
import org.meshtastic.core.resources.walk_test_running
import org.meshtastic.core.resources.walk_test_start
import org.meshtastic.core.resources.walk_test_stop
import org.meshtastic.core.resources.wardrive_import_empty
import org.meshtastic.core.resources.wardrive_import_failed
import org.meshtastic.core.resources.wardrive_import_not_geojson
import org.meshtastic.core.resources.wardrive_import_stored

/**
 * The walk test's controls: which node to trace and how often. It can only be started while a session records, and what
 * it is doing is always on screen with a way to stop it.
 */
@Composable
internal fun WalkTestCard(
    state: WalkTestState,
    nodes: List<Node>,
    recording: Boolean,
    onStart: (Node, Int) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var picked by remember { mutableStateOf<Node?>(null) }
    var interval by rememberSaveable { mutableStateOf(WALK_TEST_DEFAULT_SECONDS.toString()) }
    val seconds = walkTestInterval(interval)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = stringResource(Res.string.walk_test), style = MaterialTheme.typography.titleMedium)
            Text(text = stringResource(Res.string.walk_test_explainer), style = MaterialTheme.typography.bodySmall)
            val target = state.target
            if (target != null) {
                val name = nodes.firstOrNull { it.num == target }?.effectiveLongName ?: target.toUInt().toString()
                Text(
                    text = stringResource(Res.string.walk_test_running, name, state.intervalSeconds, state.sent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.walk_test_stop))
                }
            } else {
                NodePicker(picked = picked, nodes = nodes, onPick = { picked = it })
                OutlinedTextField(
                    value = interval,
                    onValueChange = { interval = it },
                    label = {
                        Text(
                            stringResource(Res.string.walk_test_interval, WALK_TEST_MIN_SECONDS, WALK_TEST_MAX_SECONDS),
                        )
                    },
                    isError = seconds == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!recording) {
                    Text(
                        text = stringResource(Res.string.walk_test_needs_session),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = {
                        val node = picked
                        if (node != null && seconds != null) onStart(node, seconds)
                    },
                    enabled = recording && picked != null && seconds != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(Res.string.walk_test_start))
                }
            }
        }
    }
}

@Composable
private fun NodePicker(picked: Node?, nodes: List<Node>, onPick: (Node) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(picked?.effectiveLongName ?: stringResource(Res.string.walk_test_pick_node))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            nodes.forEach { node ->
                DropdownMenuItem(
                    text = { Text(node.effectiveLongName) },
                    onClick = {
                        open = false
                        onPick(node)
                    },
                )
            }
        }
    }
}

/** What the last import did, in words; failures in red by the caller. */
@Composable
internal fun importOutcomeText(outcome: WardriveImportOutcome): String = when (outcome) {
    is WardriveImportOutcome.Stored ->
        stringResource(Res.string.wardrive_import_stored, outcome.packets, outcome.skipped)

    WardriveImportOutcome.NotGeoJson -> stringResource(Res.string.wardrive_import_not_geojson)

    WardriveImportOutcome.Empty -> stringResource(Res.string.wardrive_import_empty)

    WardriveImportOutcome.Failed -> stringResource(Res.string.wardrive_import_failed)
}
