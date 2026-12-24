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
@file:OptIn(ExperimentalLayoutApi::class)

package org.meshtastic.feature.node.nexus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_one_node_only
import org.meshtastic.core.resources.nexus_scan
import org.meshtastic.core.resources.nexus_scan_bad
import org.meshtastic.core.resources.nexus_scan_best
import org.meshtastic.core.resources.nexus_scan_cancel
import org.meshtastic.core.resources.nexus_scan_cancel_note
import org.meshtastic.core.resources.nexus_scan_minutes
import org.meshtastic.core.resources.nexus_scan_noise
import org.meshtastic.core.resources.nexus_scan_preset
import org.meshtastic.core.resources.nexus_scan_refused
import org.meshtastic.core.resources.nexus_scan_start
import org.meshtastic.core.resources.nexus_scan_sweep
import org.meshtastic.core.resources.nexus_scan_text
import org.meshtastic.core.resources.nexus_scan_warn
import org.meshtastic.core.resources.nexus_scan_warn_sweep
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.NEXUS_SCAN_DEFAULT_MINUTES
import org.meshtastic.feature.node.model.NEXUS_SCAN_MINUTES
import org.meshtastic.feature.node.model.NEXUS_SCAN_PRESETS
import org.meshtastic.feature.node.model.NexusPresetScan
import org.meshtastic.feature.node.model.NexusPresetScanReading
import org.meshtastic.feature.node.model.NexusScanCommands
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.nexusPresetNameOrNull

/** The firmware runs a scan and a sleep only when it is told to that one node. */
internal val NexusTarget.isOneNode: Boolean
    get() = this == NexusTarget.Local || this is NexusTarget.Device

/** Listening on other presets for a while: the form, and every result still in the conversation. */
internal fun LazyListScope.nexusScanItems(state: NexusConfigUiState, onCommand: (NexusPendingCommand) -> Unit) {
    item(key = "scan-form") { ScanCard(ready = state.target.isOneNode, onCommand = onCommand) }
    items(state.scans, key = { "scan-${it.uuid}" }) { reading -> ScanResultCard(reading) }
    if (state.exchanges.isNotEmpty()) item(key = "replies") { NexusRepliesSection(state.exchanges) }
}

@Composable
private fun ScanCard(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf(NEXUS_SCAN_DEFAULT_MINUTES.toString()) }
    val preset = nexusPresetNameOrNull(name)
    val minutes = time.trim().toIntOrNull()?.takeIf { it in NEXUS_SCAN_MINUTES }
    val away = stringResource(Res.string.nexus_scan_warn, minutes ?: 0)
    val sweepAway = stringResource(Res.string.nexus_scan_warn_sweep)
    NexusConfigCard(title = stringResource(Res.string.nexus_scan)) {
        NexusNote(stringResource(Res.string.nexus_scan_text))
        if (!ready) NexusNote(stringResource(Res.string.nexus_one_node_only), error = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NEXUS_SCAN_PRESETS.forEach { option ->
                FilterChip(selected = preset == option, onClick = { name = option }, label = { Text(option) })
            }
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(Res.string.nexus_scan_preset)) },
            isError = name.isNotBlank() && preset == null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = time,
            onValueChange = { time = it },
            label = { Text(stringResource(Res.string.nexus_scan_minutes)) },
            isError = minutes == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (preset != null && minutes != null) {
                        onCommand(NexusPendingCommand(NexusScanCommands.scan(preset, minutes), listOf(away)))
                    }
                },
                enabled = ready && preset != null && minutes != null,
            ) {
                Text(stringResource(Res.string.nexus_scan_start))
            }
            OutlinedButton(
                onClick = {
                    minutes?.let {
                        onCommand(NexusPendingCommand(NexusScanCommands.sweep(it), listOf(away, sweepAway)))
                    }
                },
                enabled = ready && minutes != null,
            ) {
                Text(stringResource(Res.string.nexus_scan_sweep))
            }
            OutlinedButton(onClick = { onCommand(NexusPendingCommand(NexusScanCommands.CANCEL)) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_scan_cancel))
            }
        }
        NexusNote(stringResource(Res.string.nexus_scan_cancel_note))
    }
}

@Composable
private fun ScanResultCard(reading: NexusPresetScanReading) {
    val scan = reading.result
    NexusConfigCard(
        title = scan.preset,
        trailing = { NexusNote(listOfNotNull("${scan.minutes} min", scan.step).joinToString(" · ")) },
    ) {
        NexusNote("${reading.senderName} · ${scan.link}")
        ScanPackets(scan)
        scan.noise?.let {
            val average = NumberFormatter.format(it.average, 1)
            val deviation = NumberFormatter.format(it.deviation, 1)
            NexusNote(stringResource(Res.string.nexus_scan_noise, average, deviation, it.min, it.max))
        }
        scan.best?.let { NexusNote(stringResource(Res.string.nexus_scan_best, it)) }
        NexusNote(DateFormatter.formatDateTime(reading.time))
    }
}

@Composable
private fun ScanPackets(scan: NexusPresetScan) {
    val packets = scan.packets
    if (packets == null) {
        NexusNote(stringResource(Res.string.nexus_scan_refused), error = true)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatTile("Meshtastic", packets.meshtastic.toString(), Modifier.weight(1f))
            StatTile("MeshCore", packets.meshCore.toString(), Modifier.weight(1f))
            StatTile("RNode", packets.rnode.toString(), Modifier.weight(1f))
            StatTile("?", packets.unclear.toString(), Modifier.weight(1f))
        }
        if (packets.bad > 0) NexusNote(stringResource(Res.string.nexus_scan_bad, packets.bad), error = true)
    }
}
