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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_jc_off
import org.meshtastic.core.resources.nexus_jc_read
import org.meshtastic.core.resources.nexus_jc_set
import org.meshtastic.core.resources.nexus_one_node_only
import org.meshtastic.core.resources.nexus_sleep_battery
import org.meshtastic.core.resources.nexus_sleep_battery_switch
import org.meshtastic.core.resources.nexus_sleep_battery_text
import org.meshtastic.core.resources.nexus_sleep_from
import org.meshtastic.core.resources.nexus_sleep_minutes
import org.meshtastic.core.resources.nexus_sleep_not_supported
import org.meshtastic.core.resources.nexus_sleep_now
import org.meshtastic.core.resources.nexus_sleep_now_text
import org.meshtastic.core.resources.nexus_sleep_start
import org.meshtastic.core.resources.nexus_sleep_until
import org.meshtastic.core.resources.nexus_sleep_until_button
import org.meshtastic.core.resources.nexus_sleep_warn_button
import org.meshtastic.core.resources.nexus_sleep_warn_now
import org.meshtastic.core.resources.nexus_sleep_warn_window
import org.meshtastic.core.resources.nexus_sleep_winter
import org.meshtastic.core.resources.nexus_sleep_winter_now
import org.meshtastic.core.resources.nexus_sleep_winter_off
import org.meshtastic.core.resources.nexus_sleep_winter_text
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.NexusSleepCommands
import org.meshtastic.feature.node.model.NexusSleepState
import org.meshtastic.feature.node.model.nexusClockOrNull

/** Super deep sleep: every day through a window, on a flat battery, or now. */
internal fun LazyListScope.nexusSleepItems(
    state: NexusConfigUiState,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val ready = state.target.isReady
    if (state.sleep?.notSupported == true) {
        item(key = "sleep-none") { NexusNote(stringResource(Res.string.nexus_sleep_not_supported), error = true) }
    }
    item(key = "sleep-winter") { WinterCard(state.sleep, ready, onRead, onCommand) }
    item(key = "sleep-battery") { BatterySleepCard(state.sleep, ready, onRead, onCommand) }
    item(key = "sleep-now") { SleepNowCard(ready = state.target.isOneNode, onCommand = onCommand) }
    if (state.exchanges.isNotEmpty()) item(key = "replies") { NexusRepliesSection(state.exchanges) }
}

@Composable
private fun ReadButton(enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) { Text(stringResource(Res.string.nexus_jc_read)) }
}

@Composable
private fun WinterCard(
    sleep: NexusSleepState?,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val answer = sleep?.winter
    val window = answer?.window
    var start by rememberSaveable(window) { mutableStateOf(window?.start.orEmpty()) }
    var end by rememberSaveable(window) { mutableStateOf(window?.end.orEmpty()) }
    val from = nexusClockOrNull(start)
    val until = nexusClockOrNull(end)
    val warning = stringResource(Res.string.nexus_sleep_warn_window)
    NexusConfigCard(
        title = stringResource(Res.string.nexus_sleep_winter),
        trailing = { ReadButton(ready) { onRead(NexusSleepCommands.READ_WINTER) } },
    ) {
        NexusNote(stringResource(Res.string.nexus_sleep_winter_text))
        if (answer != null) {
            NexusNote(
                window?.let { stringResource(Res.string.nexus_sleep_winter_now, it.start, it.end, it.zone) }
                    ?: stringResource(Res.string.nexus_sleep_winter_off),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = start,
                onValueChange = { start = it },
                label = { Text(stringResource(Res.string.nexus_sleep_from)) },
                isError = start.isNotBlank() && from == null,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = end,
                onValueChange = { end = it },
                label = { Text(stringResource(Res.string.nexus_sleep_until)) },
                isError = end.isNotBlank() && until == null,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (from != null && until != null) {
                        onCommand(NexusPendingCommand(NexusSleepCommands.winter(from, until), listOf(warning)))
                    }
                },
                enabled = ready && from != null && until != null && from != until,
            ) {
                Text(stringResource(Res.string.nexus_jc_set))
            }
            OutlinedButton(
                onClick = { onCommand(NexusPendingCommand(NexusSleepCommands.WINTER_OFF)) },
                enabled = ready,
            ) {
                Text(stringResource(Res.string.nexus_jc_off))
            }
        }
    }
}

@Composable
private fun BatterySleepCard(
    sleep: NexusSleepState?,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    NexusConfigCard(
        title = stringResource(Res.string.nexus_sleep_battery),
        trailing = { ReadButton(ready) { onRead(NexusSleepCommands.READ_BATTERY) } },
    ) {
        ToggleRow(
            title = stringResource(Res.string.nexus_sleep_battery_switch),
            text = stringResource(Res.string.nexus_sleep_battery_text),
            state = sleep?.batterySleep,
            enabled = ready,
        ) {
            onCommand(NexusPendingCommand(NexusSleepCommands.batterySleep(it)))
        }
    }
}

@Composable
private fun SleepNowCard(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    var time by rememberSaveable { mutableStateOf("") }
    val minutes = time.trim().toIntOrNull()?.takeIf { it in 1..MAX_SLEEP_MINUTES }
    val warning = stringResource(Res.string.nexus_sleep_warn_now)
    val buttonWarning = stringResource(Res.string.nexus_sleep_warn_button)
    NexusConfigCard(title = stringResource(Res.string.nexus_sleep_now)) {
        NexusNote(stringResource(Res.string.nexus_sleep_now_text))
        if (!ready) NexusNote(stringResource(Res.string.nexus_one_node_only), error = true)
        OutlinedTextField(
            value = time,
            onValueChange = { time = it },
            label = { Text(stringResource(Res.string.nexus_sleep_minutes)) },
            isError = time.isNotBlank() && minutes == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    minutes?.let { onCommand(NexusPendingCommand(NexusSleepCommands.sleep(it), listOf(warning))) }
                },
                enabled = ready && minutes != null,
            ) {
                Text(stringResource(Res.string.nexus_sleep_start))
            }
            OutlinedButton(
                onClick = {
                    onCommand(NexusPendingCommand(NexusSleepCommands.SLEEP, listOf(warning, buttonWarning)))
                },
                enabled = ready,
            ) {
                Text(stringResource(Res.string.nexus_sleep_until_button))
            }
        }
    }
}

/** 30 days. */
private const val MAX_SLEEP_MINUTES = 43_200
