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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.altitude
import org.meshtastic.core.resources.latitude
import org.meshtastic.core.resources.longitude
import org.meshtastic.core.resources.nexus_config_review
import org.meshtastic.core.resources.nexus_fake_position
import org.meshtastic.core.resources.nexus_fake_position_channel
import org.meshtastic.core.resources.nexus_fake_position_channel_default
import org.meshtastic.core.resources.nexus_fake_position_copy
import org.meshtastic.core.resources.nexus_fake_position_intro
import org.meshtastic.core.resources.nexus_warn_fake_position
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.fakePositionCommand
import org.meshtastic.feature.node.model.formatCoordinate

private const val FAKE_POSITION_WORD = "FAKEPOS"
private const val RECENT_EXCHANGES = 5

/**
 * Sends one position packet with chosen coordinates under a node's own id. The coordinates can be typed or copied from
 * a node that has a position. Nothing goes out without the confirmation dialog, which says what other nodes will see.
 */
@Composable
fun NexusFakePositionScreen(viewModel: NexusViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val target by viewModel.target.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val exchanges by viewModel.exchanges.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }
    val warning = stringResource(Res.string.nexus_warn_fake_position)
    val sent =
        remember(exchanges, target) {
            exchanges
                .filter { it.target == target && it.command.startsWith(FAKE_POSITION_WORD, ignoreCase = true) }
                .take(RECENT_EXCHANGES)
        }

    NexusScaffold(
        title = stringResource(Res.string.nexus_fake_position),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(Res.string.nexus_fake_position_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "target") { NexusTargetPicker(target = target, nodes = nodes, onTarget = viewModel::setTarget) }
            item(key = "form") {
                FakePositionForm(
                    nodes = nodes,
                    channels = channels,
                    enabled = target.isReady,
                    onReview = { pending = NexusPendingCommand(it, listOf(warning)) },
                )
            }
            if (sent.isNotEmpty()) item(key = "replies") { NexusRepliesSection(sent) }
        }
    }
    pending?.let { toSend ->
        NexusCommandConfirmDialog(
            pending = toSend,
            target = target,
            nodes = nodes,
            onConfirm = {
                pending = null
                viewModel.send(toSend.command)
            },
            onDismiss = { pending = null },
        )
    }
}

/** The coordinates, the channel and the way on to the confirmation; [onReview] gets the finished command. */
@Composable
private fun FakePositionForm(
    nodes: List<Node>,
    channels: List<NexusChannelOption>,
    enabled: Boolean,
    onReview: (String) -> Unit,
) {
    var latitude by rememberSaveable { mutableStateOf("") }
    var longitude by rememberSaveable { mutableStateOf("") }
    var altitude by rememberSaveable { mutableStateOf("0") }
    var channel by rememberSaveable { mutableStateOf<Int?>(null) }
    val command =
        fakePositionCommand(
            parseCoordinate(latitude),
            parseCoordinate(longitude),
            altitude.trim().toIntOrNull(),
            channel,
        )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CopyPositionButton(nodes.filter { it.validPosition != null }) { node ->
            latitude = formatCoordinate(node.latitude)
            longitude = formatCoordinate(node.longitude)
            altitude = (node.validPosition?.altitude ?: 0).toString()
        }
        CoordinateField(latitude, stringResource(Res.string.latitude), parseCoordinate(latitude) == null) {
            latitude = it
        }
        CoordinateField(longitude, stringResource(Res.string.longitude), parseCoordinate(longitude) == null) {
            longitude = it
        }
        CoordinateField(altitude, stringResource(Res.string.altitude), altitude.trim().toIntOrNull() == null) {
            altitude = it
        }
        ChannelChoice(channel = channel, channels = channels, onChannel = { channel = it })
        Button(onClick = { command?.let(onReview) }, enabled = command != null && enabled) {
            Text(stringResource(Res.string.nexus_config_review))
        }
    }
}

/** A typed coordinate; a decimal comma is accepted because many phone keyboards offer nothing else. */
private fun parseCoordinate(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

@Composable
private fun CoordinateField(value: String, label: String, isError: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = isError && value.isNotEmpty(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CopyPositionButton(nodes: List<Node>, onPick: (Node) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, enabled = nodes.isNotEmpty()) {
            Text(stringResource(Res.string.nexus_fake_position_copy))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            nodes.forEach { node ->
                DropdownMenuItem(
                    text = { Text(node.effectiveLongName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        open = false
                        onPick(node)
                    },
                )
            }
        }
    }
}

@Composable
private fun ChannelChoice(channel: Int?, channels: List<NexusChannelOption>, onChannel: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val default = stringResource(Res.string.nexus_fake_position_channel_default)
    val current = channels.firstOrNull { it.index == channel }?.let { "${it.index} ${it.name}" } ?: default
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text("${stringResource(Res.string.nexus_fake_position_channel)}: $current")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(default) },
                onClick = {
                    open = false
                    onChannel(null)
                },
            )
            channels.forEach { option ->
                DropdownMenuItem(
                    text = { Text("${option.index} ${option.name}") },
                    onClick = {
                        open = false
                        onChannel(option.index)
                    },
                )
            }
        }
    }
}
