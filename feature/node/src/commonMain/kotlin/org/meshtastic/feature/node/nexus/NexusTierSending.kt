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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_jc_set
import org.meshtastic.core.resources.nexus_tier_cr
import org.meshtastic.core.resources.nexus_tier_cr_note
import org.meshtastic.core.resources.nexus_tier_main
import org.meshtastic.core.resources.nexus_tier_mctx_auto
import org.meshtastic.core.resources.nexus_tier_mctx_note
import org.meshtastic.core.resources.nexus_tier_mctx_title
import org.meshtastic.core.resources.nexus_tier_node_default
import org.meshtastic.core.resources.nexus_tier_proto_meshcore
import org.meshtastic.core.resources.nexus_tier_proto_meshtastic
import org.meshtastic.core.resources.nexus_tier_pwr
import org.meshtastic.core.resources.nexus_tier_pwr_note
import org.meshtastic.core.resources.nexus_tier_relay_bridge
import org.meshtastic.core.resources.nexus_tier_relay_few
import org.meshtastic.core.resources.nexus_tier_relay_note
import org.meshtastic.core.resources.nexus_tier_relay_off
import org.meshtastic.core.resources.nexus_tier_relay_pick
import org.meshtastic.core.resources.nexus_tier_relay_split
import org.meshtastic.core.resources.nexus_tier_relay_title
import org.meshtastic.core.resources.nexus_tier_relay_unused
import org.meshtastic.core.resources.nexus_tier_resets
import org.meshtastic.core.resources.nexus_tier_side
import org.meshtastic.feature.node.model.NEXUS_TIER_CODING_RATES
import org.meshtastic.feature.node.model.NEXUS_TIER_POWERS
import org.meshtastic.feature.node.model.NexusTierCommands
import org.meshtastic.feature.node.model.NexusTierDetector
import org.meshtastic.feature.node.model.NexusTierNetwork
import org.meshtastic.feature.node.model.NexusTierRelay
import org.meshtastic.feature.node.model.NexusTierRelayMode
import org.meshtastic.feature.node.model.NexusTierStatus

/** `Main · SF5` or `Side 2 · SF7`. */
@Composable
internal fun tierLabel(slot: Int, spreadingFactor: Int): String {
    val name =
        if (slot == 0) stringResource(Res.string.nexus_tier_main) else stringResource(Res.string.nexus_tier_side, slot)
    return "$name · SF$spreadingFactor"
}

/**
 * The coding rate and power of one tier, under its form. Only for a tier that a node with these settings reported: the
 * firmware refuses them for a tier that is not in its table.
 */
@Composable
internal fun NexusTierSendingForm(
    slot: Int,
    reference: NexusTierStatus?,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    val detector = if (slot == 0) reference?.main else reference?.sides?.getOrNull(slot - 1)
    if (detector == null || reference?.extended != true || !reference.enabled) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (detector.codingRate != null || detector.powerDbm != null) {
            NexusNote(stringResource(Res.string.nexus_tier_resets))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(Res.string.nexus_tier_cr), style = MaterialTheme.typography.labelLarge)
        NexusNote(stringResource(Res.string.nexus_tier_cr_note))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (listOf<Int?>(null) + NEXUS_TIER_CODING_RATES).forEach { rate ->
                FilterChip(
                    selected = detector.codingRate == rate,
                    onClick = { onCommand(NexusPendingCommand(NexusTierCommands.codingRate(slot, rate))) },
                    enabled = ready,
                    label = { Text(rate?.let { "CR$it" } ?: stringResource(Res.string.nexus_tier_node_default)) },
                )
            }
        }
        PowerField(slot, detector, ready, onCommand)
    }
}

@Composable
private fun PowerField(
    slot: Int,
    detector: NexusTierDetector,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    var text by rememberSaveable(slot, detector) { mutableStateOf(detector.powerDbm?.toString().orEmpty()) }
    val power = text.trim().toIntOrNull()?.takeIf { it in NEXUS_TIER_POWERS }
    NexusNote(stringResource(Res.string.nexus_tier_pwr_note))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // A plain keyboard: number keyboards often have no minus sign, and -9 is a valid power.
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(POWER_LENGTH) },
            label = { Text(stringResource(Res.string.nexus_tier_pwr)) },
            isError = text.isNotBlank() && power == null,
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = { power?.let { onCommand(NexusPendingCommand(NexusTierCommands.power(slot, it))) } },
            enabled = ready && power != null,
        ) {
            Text(stringResource(Res.string.nexus_jc_set))
        }
        OutlinedButton(
            onClick = { onCommand(NexusPendingCommand(NexusTierCommands.power(slot, null))) },
            enabled = ready && detector.powerDbm != null,
        ) {
            Text(stringResource(Res.string.nexus_tier_node_default))
        }
    }
}

/** The tier MeshCore goes out on: automatic, or one that carries it. */
@Composable
internal fun NexusTierMeshCoreCard(
    reference: NexusTierStatus,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    NexusConfigCard(title = stringResource(Res.string.nexus_tier_mctx_title), modifier = modifier) {
        NexusNote(stringResource(Res.string.nexus_tier_mctx_note))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = reference.meshCoreTx == null,
                onClick = { onCommand(NexusPendingCommand(NexusTierCommands.meshCoreTx(null))) },
                enabled = ready,
                label = { Text(stringResource(Res.string.nexus_tier_mctx_auto)) },
            )
            reference.tiersFor(NexusTierNetwork.MESHCORE).forEach { (slot, detector) ->
                FilterChip(
                    selected = reference.meshCoreTx == slot,
                    onClick = { onCommand(NexusPendingCommand(NexusTierCommands.meshCoreTx(slot))) },
                    enabled = ready,
                    label = { Text(tierLabel(slot, detector.spreadingFactor)) },
                )
            }
        }
    }
}

/** Relaying between two tiers, one part for Meshtastic and one for MeshCore. */
@Composable
internal fun NexusTierRelayCard(
    reference: NexusTierStatus,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
    modifier: Modifier = Modifier,
) {
    NexusConfigCard(title = stringResource(Res.string.nexus_tier_relay_title), modifier = modifier) {
        NexusNote(stringResource(Res.string.nexus_tier_relay_note))
        NexusTierNetwork.entries.forEachIndexed { index, network ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RelayForm(network, reference, ready, onCommand)
        }
    }
}

private val NexusTierNetwork.labelRes: StringResource
    get() =
        when (this) {
            NexusTierNetwork.MESHTASTIC -> Res.string.nexus_tier_proto_meshtastic
            NexusTierNetwork.MESHCORE -> Res.string.nexus_tier_proto_meshcore
        }

private val NexusTierRelayMode.labelRes: StringResource
    get() =
        when (this) {
            NexusTierRelayMode.SPLIT -> Res.string.nexus_tier_relay_split
            NexusTierRelayMode.BRIDGE -> Res.string.nexus_tier_relay_bridge
        }

/** The two tiers are picked first, then what to do between them; with exactly two there is nothing to pick. */
@Composable
private fun RelayForm(
    network: NexusTierNetwork,
    reference: NexusTierStatus,
    ready: Boolean,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val relay = reference.relays[network]
    val tiers = reference.tiersFor(network)
    val available = tiers.map { it.second.spreadingFactor }
    var picked by
        rememberSaveable(relay, available) {
            val current = relay?.let { listOf(it.lowSf, it.highSf) }.orEmpty().filter { it in available }
            mutableStateOf(if (available.size == PAIR) available else current)
        }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RelayTitle(network, relay)
        if (tiers.size < PAIR) {
            NexusNote(stringResource(Res.string.nexus_tier_relay_few))
        } else {
            NexusNote(stringResource(Res.string.nexus_tier_relay_pick))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tiers.forEach { (slot, detector) ->
                    val sf = detector.spreadingFactor
                    FilterChip(
                        selected = sf in picked,
                        // A third choice replaces the older of the two.
                        onClick = { picked = if (sf in picked) picked - sf else (picked + sf).takeLast(PAIR) },
                        label = { Text(tierLabel(slot, sf)) },
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusTierRelayMode.entries.forEach { mode ->
                Button(
                    onClick = {
                        val command = NexusTierCommands.relay(network, mode, picked[0], picked[1])
                        onCommand(NexusPendingCommand(command))
                    },
                    enabled = ready && picked.size == PAIR,
                ) {
                    Text(stringResource(mode.labelRes))
                }
            }
            OutlinedButton(
                onClick = { onCommand(NexusPendingCommand(NexusTierCommands.relayOff(network))) },
                // After a cut reply a relay may be set without the app knowing.
                enabled = ready && (relay != null || reference.cut),
            ) {
                Text(stringResource(Res.string.nexus_tier_relay_off))
            }
        }
    }
}

@Composable
private fun RelayTitle(network: NexusTierNetwork, relay: NexusTierRelay?) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(network.labelRes),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
        )
        if (relay != null) {
            NexusPill(
                text = "${stringResource(relay.mode.labelRes)} SF${relay.lowSf} ↔ SF${relay.highSf}",
                container = if (relay.active) scheme.primary else scheme.errorContainer,
                content = if (relay.active) scheme.onPrimary else scheme.onErrorContainer,
            )
        }
    }
    if (relay?.active == false) NexusNote(stringResource(Res.string.nexus_tier_relay_unused), error = true)
}

private const val PAIR = 2
private const val POWER_LENGTH = 3
