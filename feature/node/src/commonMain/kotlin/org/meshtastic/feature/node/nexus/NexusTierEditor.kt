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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_tier_main_note
import org.meshtastic.core.resources.nexus_tier_override_channel
import org.meshtastic.core.resources.nexus_tier_overrides_none
import org.meshtastic.core.resources.nexus_tier_overrides_unread
import org.meshtastic.core.resources.nexus_tier_problem_duplicate
import org.meshtastic.core.resources.nexus_tier_problem_main
import org.meshtastic.core.resources.nexus_tier_problem_order
import org.meshtastic.core.resources.nexus_tier_problem_spread
import org.meshtastic.core.resources.nexus_tier_protocol
import org.meshtastic.core.resources.nexus_tier_read_overrides
import org.meshtastic.core.resources.nexus_tier_remove_side
import org.meshtastic.core.resources.nexus_tier_set_main
import org.meshtastic.core.resources.nexus_tier_set_side
import org.meshtastic.core.resources.nexus_tier_sf
import org.meshtastic.core.resources.nexus_tier_side
import org.meshtastic.core.resources.nexus_tier_syncword
import org.meshtastic.core.resources.nexus_tier_tx_channel
import org.meshtastic.core.resources.nexus_tier_tx_channel_clear
import org.meshtastic.core.resources.nexus_tier_tx_channel_title
import org.meshtastic.core.resources.nexus_tier_tx_note
import org.meshtastic.core.resources.nexus_tier_tx_title
import org.meshtastic.core.ui.icon.Close
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.feature.node.model.NEXUS_TIER_MAX_SF
import org.meshtastic.feature.node.model.NEXUS_TIER_MAX_SIDES
import org.meshtastic.feature.node.model.NEXUS_TIER_MIN_SF
import org.meshtastic.feature.node.model.NexusTierCommands
import org.meshtastic.feature.node.model.NexusTierOverrides
import org.meshtastic.feature.node.model.NexusTierProtocol
import org.meshtastic.feature.node.model.NexusTierSideProblem
import org.meshtastic.feature.node.model.NexusTierStatus
import org.meshtastic.feature.node.model.formatNexusSyncword
import org.meshtastic.feature.node.model.nexusTierSideProblem
import org.meshtastic.feature.node.model.parseNexusSyncword

/** A protocol and its syncword; picking a protocol fills in the syncword the firmware's presets use for it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProtocolFields(
    protocol: NexusTierProtocol,
    syncword: String,
    onProtocol: (NexusTierProtocol) -> Unit,
    onSyncword: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.nexus_tier_protocol), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NexusTierProtocol.entries.forEach { choice ->
                FilterChip(
                    selected = choice == protocol,
                    onClick = {
                        onProtocol(choice)
                        onSyncword(formatNexusSyncword(choice.defaultSyncword))
                    },
                    label = { Text(stringResource(choice.labelRes)) },
                )
            }
        }
        OutlinedTextField(
            value = syncword,
            onValueChange = { onSyncword(it.take(SYNCWORD_LENGTH)) },
            label = { Text(stringResource(Res.string.nexus_tier_syncword)) },
            isError = parseNexusSyncword(syncword) == null,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * The form under the main row. With [reference] (the one table last read from the target) the forms start from the
 * node's values and say why the firmware would refuse a choice; without it everything can still be sent and the
 * firmware answers.
 */
@Composable
internal fun NexusTierMainForm(reference: NexusTierStatus?, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val known = reference?.main
    var protocol by rememberSaveable(known) { mutableStateOf(known?.protocol ?: NexusTierProtocol.MESHTASTIC) }
    var syncword by
        rememberSaveable(known) { mutableStateOf(formatNexusSyncword(known?.syncword ?: protocol.defaultSyncword)) }
    Column(modifier = Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NexusNote(stringResource(Res.string.nexus_tier_main_note))
        ProtocolFields(protocol, syncword, onProtocol = { protocol = it }, onSyncword = { syncword = it })
        val word = parseNexusSyncword(syncword)
        Button(
            onClick = { word?.let { onCommand(NexusPendingCommand(NexusTierCommands.main(protocol, it))) } },
            enabled = ready && word != null,
        ) {
            Text(stringResource(Res.string.nexus_tier_set_main))
        }
        NexusTierSendingForm(0, reference, ready, onCommand)
    }
}

@Composable
private fun sideProblemText(problem: NexusTierSideProblem, reference: NexusTierStatus): String = when (problem) {
    NexusTierSideProblem.OUT_OF_ORDER ->
        stringResource(Res.string.nexus_tier_problem_order, reference.sides.size + 1)

    NexusTierSideProblem.NOT_ABOVE_MAIN ->
        stringResource(Res.string.nexus_tier_problem_main, reference.main.spreadingFactor)

    NexusTierSideProblem.DUPLICATE -> stringResource(Res.string.nexus_tier_problem_duplicate)

    NexusTierSideProblem.SPREAD ->
        stringResource(Res.string.nexus_tier_problem_spread, reference.main.spreadingFactor)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpreadingFactorRow(selected: Int, mainSf: Int?, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.nexus_tier_sf), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (sf in NEXUS_TIER_MIN_SF..NEXUS_TIER_MAX_SF) {
                FilterChip(
                    selected = sf == selected,
                    onClick = { onPick(sf) },
                    enabled = mainSf == null || sf > mainSf,
                    label = { Text("SF$sf") },
                )
            }
        }
    }
}

/** The form under side [slot]'s row: its spreading factor, what it carries, and the way to set or remove it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NexusTierSideForm(
    slot: Int,
    reference: NexusTierStatus?,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val known = reference?.sides?.getOrNull(slot - 1)
    var sf by
        rememberSaveable(known) {
            mutableIntStateOf(
                known?.spreadingFactor
                    ?: ((reference?.main?.spreadingFactor ?: DEFAULT_MAIN_SF) + slot).coerceAtMost(NEXUS_TIER_MAX_SF),
            )
        }
    var protocol by rememberSaveable(known) { mutableStateOf(known?.protocol ?: NexusTierProtocol.MESHTASTIC) }
    var syncword by
        rememberSaveable(known) { mutableStateOf(formatNexusSyncword(known?.syncword ?: protocol.defaultSyncword)) }
    Column(modifier = Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SpreadingFactorRow(selected = sf, mainSf = reference?.main?.spreadingFactor, onPick = { sf = it })
        ProtocolFields(protocol, syncword, onProtocol = { protocol = it }, onSyncword = { syncword = it })
        val problem = reference?.let { nexusTierSideProblem(it, slot, sf) }
        if (problem != null) NexusNote(sideProblemText(problem, reference), error = true)
        val word = parseNexusSyncword(syncword)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    word?.let { onCommand(NexusPendingCommand(NexusTierCommands.side(slot, sf, protocol, it))) }
                },
                enabled = ready && word != null && problem == null,
            ) {
                Text(stringResource(Res.string.nexus_tier_set_side, slot))
            }
            OutlinedButton(
                onClick = { onCommand(NexusPendingCommand(NexusTierCommands.sideOff(slot))) },
                enabled = ready && (reference == null || known != null),
            ) {
                Text(stringResource(Res.string.nexus_tier_remove_side, slot))
            }
        }
        NexusTierSendingForm(slot, reference, ready, onCommand)
    }
}

/** The sides Meshtastic may send on, as (slot, label): from the table when one was read, else all three slots. */
@Composable
private fun transmitChoices(reference: NexusTierStatus?): List<Pair<Int, String>> =
    reference?.meshtasticSides?.map { slot ->
        slot to stringResource(Res.string.nexus_tier_side, slot) + " · SF${reference.sides[slot - 1].spreadingFactor}"
    } ?: (1..NEXUS_TIER_MAX_SIDES).map { it to stringResource(Res.string.nexus_tier_side, it) }

/**
 * Where Meshtastic sends: one side for everything, and under it the channels that have a side of their own. [overrides]
 * is the channel list last read, or null when none was.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NexusTierTransmitCard(
    reference: NexusTierStatus?,
    overrides: NexusTierOverrides?,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val choices = transmitChoices(reference)
    NexusConfigCard(title = stringResource(Res.string.nexus_tier_tx_title)) {
        NexusNote(stringResource(Res.string.nexus_tier_tx_note))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Only a node that prints its table the new way has this choice, and only a main tier with Meshtastic on
            // it.
            if (reference?.extended == true && reference.main.carriesMeshtastic) {
                FilterChip(
                    selected = reference.txOnMain,
                    onClick = { onCommand(NexusPendingCommand(NexusTierCommands.TX_MAIN)) },
                    enabled = ready,
                    label = { Text(tierLabel(0, reference.main.spreadingFactor)) },
                )
            }
            choices.forEach { (slot, label) ->
                FilterChip(
                    selected = reference?.txSlot == slot,
                    onClick = { onCommand(NexusPendingCommand(NexusTierCommands.tx(slot))) },
                    enabled = ready,
                    label = { Text(label) },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(Res.string.nexus_tier_tx_channel_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            TextButton(onClick = { onRead(NexusTierCommands.OVERRIDES) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_tier_read_overrides))
            }
        }
        overrides?.let { ChannelOverrides(it, ready, onCommand) }
        ChannelOverrideForm(choices, ready, onCommand)
    }
}

/** The channels that have their own side, each with the way to give it back to the table's side. */
@Composable
private fun ChannelOverrides(overrides: NexusTierOverrides, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    Column {
        if (overrides.total == 0) NexusNote(stringResource(Res.string.nexus_tier_overrides_none))
        if (overrides.unread > 0) {
            NexusNote(stringResource(Res.string.nexus_tier_overrides_unread, overrides.unread), error = true)
        }
        overrides.entries.forEach { override ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(Res.string.nexus_tier_override_channel, override.channel, override.name),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                NexusPill(
                    "SF${override.spreadingFactor}",
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = {
                        onCommand(NexusPendingCommand(NexusTierCommands.txChannel(override.channel.toString(), null)))
                    },
                    enabled = ready,
                ) {
                    Icon(
                        MeshtasticIcons.Close,
                        contentDescription = stringResource(Res.string.nexus_tier_tx_channel_clear),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChannelOverrideForm(
    choices: List<Pair<Int, String>>,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    var channel by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = channel,
            onValueChange = { channel = it.take(CHANNEL_LENGTH) },
            label = { Text(stringResource(Res.string.nexus_tier_tx_channel)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val named = ready && channel.isNotBlank()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
            choices.forEach { (slot, label) ->
                OutlinedButton(
                    onClick = { onCommand(NexusPendingCommand(NexusTierCommands.txChannel(channel, slot))) },
                    enabled = named,
                ) {
                    Text(label)
                }
            }
            TextButton(
                onClick = { onCommand(NexusPendingCommand(NexusTierCommands.txChannel(channel, null))) },
                enabled = named,
            ) {
                Text(stringResource(Res.string.nexus_tier_tx_channel_clear))
            }
        }
    }
}

private const val SYNCWORD_LENGTH = 4
private const val CHANNEL_LENGTH = 24
private const val DEFAULT_MAIN_SF = 5
