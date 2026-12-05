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
package org.meshtastic.feature.node.adsb

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.AdsbFix
import org.meshtastic.core.model.Aircraft
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.adsb_age
import org.meshtastic.core.resources.adsb_airspeed
import org.meshtastic.core.resources.adsb_app_stats
import org.meshtastic.core.resources.adsb_check
import org.meshtastic.core.resources.adsb_clear
import org.meshtastic.core.resources.adsb_count
import org.meshtastic.core.resources.adsb_feet
import org.meshtastic.core.resources.adsb_ground_speed
import org.meshtastic.core.resources.adsb_guessed
import org.meshtastic.core.resources.adsb_heading
import org.meshtastic.core.resources.adsb_last_batch
import org.meshtastic.core.resources.adsb_last_reply
import org.meshtastic.core.resources.adsb_no_batch
import org.meshtastic.core.resources.adsb_no_position
import org.meshtastic.core.resources.adsb_no_reply
import org.meshtastic.core.resources.adsb_node_status
import org.meshtastic.core.resources.adsb_none
import org.meshtastic.core.resources.adsb_not_supported
import org.meshtastic.core.resources.adsb_note
import org.meshtastic.core.resources.adsb_rssi
import org.meshtastic.core.resources.adsb_show_on_map
import org.meshtastic.core.resources.adsb_show_on_map_summary
import org.meshtastic.core.resources.adsb_title
import org.meshtastic.core.resources.adsb_turn_off
import org.meshtastic.core.resources.adsb_turn_on
import org.meshtastic.core.resources.adsb_turn_raw_on
import org.meshtastic.core.resources.adsb_vertical_rate
import org.meshtastic.core.resources.adsb_warn_on
import org.meshtastic.core.resources.adsb_warn_raw
import org.meshtastic.core.ui.component.SwitchPreference
import org.meshtastic.core.ui.util.AIRCRAFT_STALE_MILLIS
import org.meshtastic.core.ui.util.LocalAircraftMapProvider
import org.meshtastic.core.ui.util.toAircraftMapItems
import org.meshtastic.feature.node.model.AdsbCommands
import org.meshtastic.feature.node.model.AdsbReply
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.rawTunnelOff
import org.meshtastic.feature.node.nexus.NexusCommandConfirmDialog
import org.meshtastic.feature.node.nexus.NexusNote
import org.meshtastic.feature.node.nexus.NexusPendingCommand
import org.meshtastic.feature.node.nexus.NexusScaffold

private const val MAP_HEIGHT_DP = 320
private const val COORDINATE_DECIMALS = 4
private const val MILLIS_PER_SECOND = 1000
private const val SECONDS_PER_MINUTE = 60

/** The RAW command as the confirm dialog shows it: the target line already says it goes to the connected node. */
private const val RAW_ON = "FEATURES RAW ON"

/** Aircraft from an OxiMesh node in ADS-B mode, on a map and in a list, with `SETADSB` for the connected node. */
@Composable
fun AdsbScreen(viewModel: AdsbViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val showOnMap by viewModel.showOnMap.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<NexusPendingCommand?>(null) }
    val mapItems = remember(state.aircraft, state.now) { state.aircraft.toAircraftMapItems(state.now) }
    val warnOn = stringResource(Res.string.adsb_warn_on)

    NexusScaffold(
        title = stringResource(Res.string.adsb_title),
        onNavigateUp = onNavigateUp,
        modifier = modifier,
    ) { inner ->
        LazyColumn(
            modifier = inner.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "note") { NexusNote(stringResource(Res.string.adsb_note)) }
            item(key = "buttons") {
                CommandButtons(
                    onStatus = { viewModel.send(AdsbCommands.STATUS) },
                    onOn = { pending = NexusPendingCommand(AdsbCommands.ON, listOf(warnOn)) },
                    onOff = { pending = NexusPendingCommand(AdsbCommands.OFF) },
                )
            }
            item(key = "status") {
                NodeStatus(reply = state.reply, onRawOn = { pending = NexusPendingCommand(RAW_ON) })
            }
            item(key = "stats") { AppStats(state) }
            item(key = "map") {
                LocalAircraftMapProvider.current(
                    mapItems,
                    Modifier.fillMaxWidth().height(MAP_HEIGHT_DP.dp).clip(MaterialTheme.shapes.medium),
                )
            }
            item(key = "show") {
                SwitchPreference(
                    title = stringResource(Res.string.adsb_show_on_map),
                    summary = stringResource(Res.string.adsb_show_on_map_summary),
                    checked = showOnMap,
                    enabled = true,
                    onCheckedChange = viewModel::setShowOnMap,
                )
            }
            item(key = "count") { CountRow(state.aircraft, onClear = viewModel::clear) }
            if (state.aircraft.isEmpty()) {
                item(key = "none") { NexusNote(stringResource(Res.string.adsb_none)) }
            }
            items(state.aircraft, key = { it.icao }) { aircraft -> AircraftRow(aircraft, state.now) }
        }
    }

    pending?.let { command ->
        NexusCommandConfirmDialog(
            pending = command,
            target = NexusTarget.Local,
            nodes = emptyList(),
            onConfirm = {
                if (command.command == RAW_ON) viewModel.turnRawOn() else viewModel.send(command.command)
                pending = null
            },
            onDismiss = { pending = null },
        )
    }
}

@Composable
private fun CommandButtons(onStatus: () -> Unit, onOn: () -> Unit, onOff: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onStatus) { Text(stringResource(Res.string.adsb_check)) }
        Button(onClick = onOn) { Text(stringResource(Res.string.adsb_turn_on)) }
        OutlinedButton(onClick = onOff) { Text(stringResource(Res.string.adsb_turn_off)) }
    }
}

/** The node's last `SETADSB` answer, and the RAW warning when frames can't reach the phone. */
@Composable
private fun NodeStatus(reply: AdsbReply?, onRawOn: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (reply == null) {
            NexusNote(stringResource(Res.string.adsb_no_reply))
            return@Column
        }
        Text(
            text = stringResource(Res.string.adsb_last_reply, ago(reply.time), reply.text),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
        )
        reply.status?.let { status ->
            Text(
                text =
                stringResource(
                    Res.string.adsb_node_status,
                    if (status.on) "ON" else "OFF",
                    status.frames.toString(),
                    status.bad.toString(),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!status.supported) NexusNote(stringResource(Res.string.adsb_not_supported), error = true)
        }
        if (reply.rawTunnelOff()) {
            NexusNote(stringResource(Res.string.adsb_warn_raw), error = true)
            TextButton(onClick = onRawOn) { Text(stringResource(Res.string.adsb_turn_raw_on)) }
        }
    }
}

@Composable
private fun AppStats(state: AdsbUiState) {
    val stats = state.stats
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = stringResource(Res.string.adsb_app_stats, stats.frames, stats.batches, stats.rejected),
            style = MaterialTheme.typography.bodySmall,
            color = if (stats.rejected > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        val last = stats.lastBatchAt
        NexusNote(
            if (last == null) {
                stringResource(Res.string.adsb_no_batch)
            } else {
                stringResource(Res.string.adsb_last_batch, age(state.now - last))
            },
        )
    }
}

@Composable
private fun CountRow(aircraft: List<Aircraft>, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.adsb_count, aircraft.size, aircraft.count { it.position != null }),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear, enabled = aircraft.isNotEmpty()) { Text(stringResource(Res.string.adsb_clear)) }
    }
}

/** One aircraft: call sign and address, then what it last reported. Grey once it has been quiet for a minute. */
@Composable
private fun AircraftRow(aircraft: Aircraft, now: Long) {
    val stale = now - aircraft.lastSeen > AIRCRAFT_STALE_MILLIS
    val color = if (stale) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = aircraft.label, fontWeight = FontWeight.Bold, color = color)
                Text(
                    text = aircraft.icaoHex,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                )
                Text(
                    text = stringResource(Res.string.adsb_age, age(now - aircraft.lastSeen)),
                    style = MaterialTheme.typography.bodySmall,
                    color = color,
                )
            }
            Text(text = details(aircraft), style = MaterialTheme.typography.bodyMedium, color = color)
            PositionLine(aircraft, color)
        }
    }
}

@Composable
private fun details(aircraft: Aircraft): String = listOfNotNull(
    aircraft.altitudeFeet?.let { stringResource(Res.string.adsb_feet, it.toString()) },
    aircraft.speedKnots?.let {
        val speed = it.toInt().toString()
        stringResource(if (aircraft.airspeed) Res.string.adsb_airspeed else Res.string.adsb_ground_speed, speed)
    },
    aircraft.headingDegrees?.let { stringResource(Res.string.adsb_heading, it.toInt().toString()) },
    aircraft.verticalRateFpm?.let {
        stringResource(Res.string.adsb_vertical_rate, if (it > 0) "+$it" else it.toString())
    },
    aircraft.rssi?.let { stringResource(Res.string.adsb_rssi, it.toString()) },
)
    .joinToString(" · ")

@Composable
private fun PositionLine(aircraft: Aircraft, color: Color) {
    val position = aircraft.position
    if (position == null) {
        NexusNote(stringResource(Res.string.adsb_no_position))
        return
    }
    val text =
        NumberFormatter.format(position.latitude, COORDINATE_DECIMALS) +
            ", " +
            NumberFormatter.format(position.longitude, COORDINATE_DECIMALS)
    Text(text = text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = color)
    if (aircraft.fix == AdsbFix.RECEIVER) NexusNote(stringResource(Res.string.adsb_guessed), error = true)
}

/** How long ago [time] was. */
private fun ago(time: Long): String = age(nowMillis - time)

/** [millis] as seconds under a minute, else whole minutes. */
private fun age(millis: Long): String {
    val seconds = (millis / MILLIS_PER_SECOND).coerceAtLeast(0)
    return if (seconds < SECONDS_PER_MINUTE) "$seconds s" else "${seconds / SECONDS_PER_MINUTE} min"
}
