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
@file:Suppress("TooManyFunctions")

package org.meshtastic.feature.node.nexus

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_teledia_about
import org.meshtastic.core.resources.nexus_teledia_actions
import org.meshtastic.core.resources.nexus_teledia_all_off
import org.meshtastic.core.resources.nexus_teledia_all_off_text
import org.meshtastic.core.resources.nexus_teledia_clear
import org.meshtastic.core.resources.nexus_teledia_clear_text
import org.meshtastic.core.resources.nexus_teledia_clock_not_set
import org.meshtastic.core.resources.nexus_teledia_clock_ok
import org.meshtastic.core.resources.nexus_teledia_cut_short
import org.meshtastic.core.resources.nexus_teledia_d_airtime
import org.meshtastic.core.resources.nexus_teledia_d_chutil
import org.meshtastic.core.resources.nexus_teledia_d_current
import org.meshtastic.core.resources.nexus_teledia_d_energy
import org.meshtastic.core.resources.nexus_teledia_d_temp
import org.meshtastic.core.resources.nexus_teledia_d_voltage
import org.meshtastic.core.resources.nexus_teledia_every
import org.meshtastic.core.resources.nexus_teledia_interval
import org.meshtastic.core.resources.nexus_teledia_last_send
import org.meshtastic.core.resources.nexus_teledia_needs_ina3
import org.meshtastic.core.resources.nexus_teledia_no_psram
import org.meshtastic.core.resources.nexus_teledia_not_in_firmware
import org.meshtastic.core.resources.nexus_teledia_not_read
import org.meshtastic.core.resources.nexus_teledia_off
import org.meshtastic.core.resources.nexus_teledia_parts
import org.meshtastic.core.resources.nexus_teledia_port
import org.meshtastic.core.resources.nexus_teledia_port_private
import org.meshtastic.core.resources.nexus_teledia_port_private_note
import org.meshtastic.core.resources.nexus_teledia_port_text
import org.meshtastic.core.resources.nexus_teledia_port_text_note
import org.meshtastic.core.resources.nexus_teledia_read
import org.meshtastic.core.resources.nexus_teledia_repeat
import org.meshtastic.core.resources.nexus_teledia_repeat_note
import org.meshtastic.core.resources.nexus_teledia_s_airtime
import org.meshtastic.core.resources.nexus_teledia_s_chutil
import org.meshtastic.core.resources.nexus_teledia_s_current
import org.meshtastic.core.resources.nexus_teledia_s_energy
import org.meshtastic.core.resources.nexus_teledia_s_temp
import org.meshtastic.core.resources.nexus_teledia_s_voltage
import org.meshtastic.core.resources.nexus_teledia_schedule
import org.meshtastic.core.resources.nexus_teledia_send
import org.meshtastic.core.resources.nexus_teledia_send_button
import org.meshtastic.core.resources.nexus_teledia_send_day
import org.meshtastic.core.resources.nexus_teledia_send_note
import org.meshtastic.core.resources.nexus_teledia_send_recent
import org.meshtastic.core.resources.nexus_teledia_sends_at
import org.meshtastic.core.resources.nexus_teledia_series
import org.meshtastic.core.resources.nexus_teledia_series_hint
import org.meshtastic.core.resources.nexus_teledia_set
import org.meshtastic.core.resources.nexus_teledia_set_at
import org.meshtastic.core.resources.nexus_teledia_status
import org.meshtastic.core.resources.nexus_teledia_temp_chip
import org.meshtastic.core.resources.nexus_teledia_temp_sensor
import org.meshtastic.core.resources.nexus_teledia_time
import org.meshtastic.core.resources.nexus_teledia_time_note
import org.meshtastic.core.resources.nexus_teledia_today
import org.meshtastic.core.resources.nexus_teledia_turn_series_off
import org.meshtastic.core.resources.nexus_teledia_warn_clear
import org.meshtastic.core.resources.nexus_teledia_warn_send
import org.meshtastic.core.resources.nexus_tier_state_off
import org.meshtastic.core.resources.nexus_tier_state_on
import org.meshtastic.core.ui.icon.ExpandLess
import org.meshtastic.core.ui.icon.ExpandMore
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Refresh
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.NEXUS_TELEDIA_MAX_DAYS_BACK
import org.meshtastic.feature.node.model.NexusTeleDiaAnswer
import org.meshtastic.feature.node.model.NexusTeleDiaCommands
import org.meshtastic.feature.node.model.NexusTeleDiaMessage
import org.meshtastic.feature.node.model.NexusTeleDiaReading
import org.meshtastic.feature.node.model.NexusTeleDiaSeries
import org.meshtastic.feature.node.model.NexusTeleDiaSource
import org.meshtastic.feature.node.model.NexusTeleDiaStatus
import org.meshtastic.feature.node.model.formatNexusTeleDiaTime
import org.meshtastic.feature.node.model.nexusTeleDiaBaseMinute
import org.meshtastic.feature.node.model.parseNexusTeleDiaInterval
import org.meshtastic.feature.node.model.parseNexusTeleDiaTime

/** The INA channel (1 to 3) a series reads, or null for the ones that read no INA. */
private val NexusTeleDiaSeries.inaChannel: Int?
    get() =
        when (this) {
            NexusTeleDiaSeries.INA,
            NexusTeleDiaSeries.VOLT,
            NexusTeleDiaSeries.MWH1,
            -> 1

            NexusTeleDiaSeries.INA2,
            NexusTeleDiaSeries.VOLT2,
            NexusTeleDiaSeries.MWH2,
            -> 2

            NexusTeleDiaSeries.INA3,
            NexusTeleDiaSeries.VOLT3,
            NexusTeleDiaSeries.MWH3,
            -> THIRD_CHANNEL

            else -> null
        }

@Composable
internal fun NexusTeleDiaSeries.title(): String {
    val channel = inaChannel ?: 0
    return when (this) {
        NexusTeleDiaSeries.TEMP -> stringResource(Res.string.nexus_teledia_s_temp)

        NexusTeleDiaSeries.CHUTIL -> stringResource(Res.string.nexus_teledia_s_chutil)

        NexusTeleDiaSeries.AIRTIME -> stringResource(Res.string.nexus_teledia_s_airtime)

        NexusTeleDiaSeries.INA,
        NexusTeleDiaSeries.INA2,
        NexusTeleDiaSeries.INA3,
        -> stringResource(Res.string.nexus_teledia_s_current, channel)

        NexusTeleDiaSeries.VOLT,
        NexusTeleDiaSeries.VOLT2,
        NexusTeleDiaSeries.VOLT3,
        -> stringResource(Res.string.nexus_teledia_s_voltage, channel)

        NexusTeleDiaSeries.MWH1,
        NexusTeleDiaSeries.MWH2,
        NexusTeleDiaSeries.MWH3,
        -> stringResource(Res.string.nexus_teledia_s_energy, channel)
    }
}

@Composable
private fun NexusTeleDiaSeries.description(): String {
    val channel = inaChannel ?: 0
    return when (this) {
        NexusTeleDiaSeries.TEMP -> stringResource(Res.string.nexus_teledia_d_temp)

        NexusTeleDiaSeries.CHUTIL -> stringResource(Res.string.nexus_teledia_d_chutil)

        NexusTeleDiaSeries.AIRTIME -> stringResource(Res.string.nexus_teledia_d_airtime)

        NexusTeleDiaSeries.INA,
        NexusTeleDiaSeries.INA2,
        NexusTeleDiaSeries.INA3,
        -> stringResource(Res.string.nexus_teledia_d_current, channel)

        NexusTeleDiaSeries.VOLT,
        NexusTeleDiaSeries.VOLT2,
        NexusTeleDiaSeries.VOLT3,
        -> stringResource(Res.string.nexus_teledia_d_voltage, channel)

        NexusTeleDiaSeries.MWH1,
        NexusTeleDiaSeries.MWH2,
        NexusTeleDiaSeries.MWH3,
        -> stringResource(Res.string.nexus_teledia_d_energy, channel)
    }
}

/**
 * The daily telemetry screen. When one node answered, its status drives the forms; when several did (a group, everyone)
 * each node's status is shown to read and the forms start from nothing. [onRead] sends the status request at once;
 * every change goes through [onCommand] and its confirmation. The node saves each change by itself, so there is no
 * apply or save step.
 */
internal fun LazyListScope.nexusTeleDiaItems(
    state: NexusConfigUiState,
    data: List<NexusTeleDiaMessage>,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val single = state.teleDia.singleOrNull()
    val reference = (single?.answer as? NexusTeleDiaAnswer.Status)?.status
    val ready = state.target.isReady
    item(key = "teledia-status") {
        TeleDiaStatusCard(single = single, ready = ready, onRead = { onRead(NexusTeleDiaCommands.STATUS) })
    }
    if (single == null) {
        items(state.teleDia, key = { "teledia-${it.senderNum}" }) { TeleDiaReadingCard(it) }
    }
    nexusTeleDiaDataItems(data)
    item(key = "teledia-series") { TeleDiaSeriesCard(reference, ready, onCommand) }
    item(key = "teledia-schedule") { TeleDiaScheduleCard(single, reference, ready, onCommand) }
    item(key = "teledia-send") { TeleDiaSendCard(ready, onCommand) }
    item(key = "teledia-actions") { TeleDiaActionsCard(ready, onCommand) }
    if (state.exchanges.isNotEmpty()) item(key = "teledia-replies") { NexusRepliesSection(state.exchanges) }
}

@Composable
private fun OnOffPill(enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    NexusPill(
        text = stringResource(if (enabled) Res.string.nexus_tier_state_on else Res.string.nexus_tier_state_off),
        container = if (enabled) scheme.primary else scheme.surfaceVariant,
        content = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
    )
}

/** The read button with the status of the one node that answered, or a note when none (or several) did. */
@Composable
private fun TeleDiaStatusCard(single: NexusTeleDiaReading?, ready: Boolean, onRead: () -> Unit) {
    val status = (single?.answer as? NexusTeleDiaAnswer.Status)?.status
    NexusConfigCard(
        title = single?.senderName ?: stringResource(Res.string.nexus_teledia_status),
        trailing = { status?.let { OnOffPill(it.enabled) } },
    ) {
        NexusNote(stringResource(Res.string.nexus_teledia_about))
        when {
            single == null -> NexusNote(stringResource(Res.string.nexus_teledia_not_read))
            status == null -> NexusNote(stringResource(Res.string.nexus_teledia_not_in_firmware), error = true)
            else -> TeleDiaStatusLines(status, single.senderNum)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = single?.let { DateFormatter.formatDateTime(it.time) }.orEmpty(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onRead, enabled = ready) {
                Icon(MeshtasticIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(Res.string.nexus_teledia_read), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** Everything the status said apart from the series, which have their own card. Bad news is red. */
@Composable
private fun TeleDiaStatusLines(status: NexusTeleDiaStatus, senderNum: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when (status.source) {
            NexusTeleDiaSource.NO_PSRAM -> NexusNote(stringResource(Res.string.nexus_teledia_no_psram), error = true)
            NexusTeleDiaSource.SENSOR -> NexusNote(stringResource(Res.string.nexus_teledia_temp_sensor))
            NexusTeleDiaSource.CHIP -> NexusNote(stringResource(Res.string.nexus_teledia_temp_chip))
            null -> Unit
        }
        status.clockSet?.let { set ->
            NexusNote(
                stringResource(if (set) Res.string.nexus_teledia_clock_ok else Res.string.nexus_teledia_clock_not_set),
                error = !set,
            )
        }
        status.sendMinute?.let { minute ->
            val base = formatNexusTeleDiaTime(nexusTeleDiaBaseMinute(minute, senderNum))
            NexusNote(
                stringResource(Res.string.nexus_teledia_sends_at, formatNexusTeleDiaTime(minute)) +
                    " · " +
                    stringResource(Res.string.nexus_teledia_set_at, base),
            )
        }
        status.lastSend?.let { NexusNote(stringResource(Res.string.nexus_teledia_last_send, it)) }
        if (status.partsSent != null && status.partsReceived != null) {
            NexusNote(
                stringResource(
                    Res.string.nexus_teledia_parts,
                    status.partsSent.toString(),
                    status.partsReceived.toString(),
                ),
            )
        }
        if (!status.complete) NexusNote(stringResource(Res.string.nexus_teledia_cut_short), error = true)
    }
}

/** One node's status to look at, for when several nodes answered. */
@Composable
private fun TeleDiaReadingCard(reading: NexusTeleDiaReading) {
    val status = (reading.answer as? NexusTeleDiaAnswer.Status)?.status
    NexusConfigCard(title = reading.senderName, trailing = { status?.let { OnOffPill(it.enabled) } }) {
        if (status == null) {
            NexusNote(stringResource(Res.string.nexus_teledia_not_in_firmware), error = true)
        } else {
            status.intervals.forEach { interval ->
                Text(
                    text =
                    interval.series.title() +
                        ": " +
                        stringResource(Res.string.nexus_teledia_every, interval.minutes) +
                        interval.todaySamples
                            ?.let { " · " + stringResource(Res.string.nexus_teledia_today, it) }
                            .orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TeleDiaStatusLines(status, reading.senderNum)
        }
        Text(
            text = DateFormatter.formatDateTime(reading.time),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The twelve series, one row each; tapping a row opens its interval form underneath. */
@Composable
private fun TeleDiaSeriesCard(
    reference: NexusTeleDiaStatus?,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    NexusConfigCard(title = stringResource(Res.string.nexus_teledia_series)) {
        NexusNote(stringResource(Res.string.nexus_teledia_series_hint))
        Column {
            NexusTeleDiaSeries.entries.forEachIndexed { index, series ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SeriesRow(
                    series = series,
                    reference = reference,
                    expanded = open == series.name,
                    onClick = { open = if (open == series.name) null else series.name },
                )
                AnimatedVisibility(visible = open == series.name) {
                    SeriesForm(series, reference?.interval(series)?.minutes, ready, onCommand)
                }
            }
        }
    }
}

@Composable
private fun SeriesRow(
    series: NexusTeleDiaSeries,
    reference: NexusTeleDiaStatus?,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interval = reference?.interval(series)
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(series.title(), style = MaterialTheme.typography.titleSmall)
            Text(series.description(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (series.needsThreeChannels) {
                Text(
                    stringResource(Res.string.nexus_teledia_needs_ina3),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        when {
            interval != null -> {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    NexusPill(
                        stringResource(Res.string.nexus_teledia_every, interval.minutes),
                        scheme.primaryContainer,
                        scheme.onPrimaryContainer,
                    )
                    interval.todaySamples?.let {
                        Text(
                            stringResource(Res.string.nexus_teledia_today, it),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }

            reference != null ->
                NexusPill(stringResource(Res.string.nexus_teledia_off), scheme.surfaceVariant, scheme.onSurfaceVariant)

            else -> Unit
        }
        Icon(
            imageVector = if (expanded) MeshtasticIcons.ExpandLess else MeshtasticIcons.ExpandMore,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SeriesForm(
    series: NexusTeleDiaSeries,
    current: Int?,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    var minutes by rememberSaveable(series, current) { mutableStateOf(current?.toString().orEmpty()) }
    val parsed = parseNexusTeleDiaInterval(minutes)
    Column(modifier = Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = minutes,
            onValueChange = { text -> minutes = text.filter(Char::isDigit).take(INTERVAL_LENGTH) },
            label = { Text(stringResource(Res.string.nexus_teledia_interval)) },
            isError = minutes.isNotEmpty() && parsed == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { parsed?.let { onCommand(NexusPendingCommand(NexusTeleDiaCommands.interval(series, it))) } },
                enabled = ready && parsed != null && parsed != current,
            ) {
                Text(stringResource(Res.string.nexus_teledia_set))
            }
            OutlinedButton(
                onClick = { onCommand(NexusPendingCommand(NexusTeleDiaCommands.interval(series, null))) },
                enabled = ready && current != null,
            ) {
                Text(stringResource(Res.string.nexus_teledia_turn_series_off))
            }
        }
    }
}

/** When the node sends, whether it repeats the day before, and on which port. */
@Composable
private fun TeleDiaScheduleCard(
    single: NexusTeleDiaReading?,
    reference: NexusTeleDiaStatus?,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val base = reference?.sendMinute?.let { minute -> single?.let { nexusTeleDiaBaseMinute(minute, it.senderNum) } }
    var time by rememberSaveable(base) { mutableStateOf(base?.let(::formatNexusTeleDiaTime).orEmpty()) }
    val parsed = parseNexusTeleDiaTime(time)
    NexusConfigCard(title = stringResource(Res.string.nexus_teledia_schedule)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = time,
                onValueChange = { text -> time = text.filter { it.isDigit() || it == ':' }.take(TIME_LENGTH) },
                label = { Text(stringResource(Res.string.nexus_teledia_time)) },
                isError = time.isNotEmpty() && parsed == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = { parsed?.let { onCommand(NexusPendingCommand(NexusTeleDiaCommands.time(it))) } },
                enabled = ready && parsed != null && parsed != base,
            ) {
                Text(stringResource(Res.string.nexus_teledia_set))
            }
        }
        NexusNote(stringResource(Res.string.nexus_teledia_time_note))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(Res.string.nexus_teledia_repeat), style = MaterialTheme.typography.titleSmall)
                NexusNote(stringResource(Res.string.nexus_teledia_repeat_note))
            }
            Switch(
                checked = reference?.repeat == true,
                onCheckedChange = { onCommand(NexusPendingCommand(NexusTeleDiaCommands.repeat(it))) },
                enabled = ready,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(Res.string.nexus_teledia_port), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = reference?.privatePort == false,
                onClick = { onCommand(NexusPendingCommand(NexusTeleDiaCommands.port(private = false))) },
                label = { Text(stringResource(Res.string.nexus_teledia_port_text)) },
                enabled = ready,
            )
            FilterChip(
                selected = reference?.privatePort == true,
                onClick = { onCommand(NexusPendingCommand(NexusTeleDiaCommands.port(private = true))) },
                label = { Text(stringResource(Res.string.nexus_teledia_port_private)) },
                enabled = ready,
            )
        }
        NexusNote(stringResource(Res.string.nexus_teledia_port_text_note))
        NexusNote(stringResource(Res.string.nexus_teledia_port_private_note))
    }
}

/** Sending now instead of waiting for the daily time: today and yesterday, or one stored day. */
@Composable
private fun TeleDiaSendCard(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val warning = stringResource(Res.string.nexus_teledia_warn_send)
    var days by rememberSaveable { mutableStateOf("1") }
    val daysBack = days.toIntOrNull()?.takeIf { it in 0..NEXUS_TELEDIA_MAX_DAYS_BACK }
    NexusConfigCard(title = stringResource(Res.string.nexus_teledia_send)) {
        NexusNote(stringResource(Res.string.nexus_teledia_send_note))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(Res.string.nexus_teledia_send_recent),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            FilledTonalButton(
                onClick = { onCommand(NexusPendingCommand(NexusTeleDiaCommands.SEND_RECENT, listOf(warning))) },
                enabled = ready,
            ) {
                Text(stringResource(Res.string.nexus_teledia_send_button))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = days,
                onValueChange = { text -> days = text.filter(Char::isDigit).take(1) },
                label = { Text(stringResource(Res.string.nexus_teledia_send_day)) },
                isError = daysBack == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = {
                    daysBack?.let { onCommand(NexusPendingCommand(NexusTeleDiaCommands.sendDay(it), listOf(warning))) }
                },
                enabled = ready && daysBack != null,
            ) {
                Text(stringResource(Res.string.nexus_teledia_send_button))
            }
        }
    }
}

/** Stopping every series and erasing the samples: rare and not undone by a tap, so they sit last and in red. */
@Composable
private fun TeleDiaActionsCard(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val clearWarning = stringResource(Res.string.nexus_teledia_warn_clear)
    NexusConfigCard(title = stringResource(Res.string.nexus_teledia_actions)) {
        ActionRow(
            title = stringResource(Res.string.nexus_teledia_all_off),
            text = stringResource(Res.string.nexus_teledia_all_off_text),
            enabled = ready,
            onClick = { onCommand(NexusPendingCommand(NexusTeleDiaCommands.OFF)) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ActionRow(
            title = stringResource(Res.string.nexus_teledia_clear),
            text = stringResource(Res.string.nexus_teledia_clear_text),
            enabled = ready,
            onClick = { onCommand(NexusPendingCommand(NexusTeleDiaCommands.CLEAR, listOf(clearWarning))) },
        )
    }
}

@Composable
private fun ActionRow(title: String, text: String, enabled: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NexusNote(text, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onClick, enabled = enabled) {
            Text(title, color = if (enabled) MaterialTheme.colorScheme.error else Color.Unspecified)
        }
    }
}

private const val THIRD_CHANNEL = 3
private const val INTERVAL_LENGTH = 4
private const val TIME_LENGTH = 5
