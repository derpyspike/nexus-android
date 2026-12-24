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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_tier_actions
import org.meshtastic.core.resources.nexus_tier_clear
import org.meshtastic.core.resources.nexus_tier_clear_text
import org.meshtastic.core.resources.nexus_tier_cut
import org.meshtastic.core.resources.nexus_tier_detectors
import org.meshtastic.core.resources.nexus_tier_empty
import org.meshtastic.core.resources.nexus_tier_load
import org.meshtastic.core.resources.nexus_tier_main
import org.meshtastic.core.resources.nexus_tier_no_radio
import org.meshtastic.core.resources.nexus_tier_none
import org.meshtastic.core.resources.nexus_tier_not_read
import org.meshtastic.core.resources.nexus_tier_preset_cat
import org.meshtastic.core.resources.nexus_tier_preset_cat_text
import org.meshtastic.core.resources.nexus_tier_preset_eu868
import org.meshtastic.core.resources.nexus_tier_preset_eu868_text
import org.meshtastic.core.resources.nexus_tier_preset_madrid
import org.meshtastic.core.resources.nexus_tier_preset_madrid_text
import org.meshtastic.core.resources.nexus_tier_preset_madtest1
import org.meshtastic.core.resources.nexus_tier_preset_madtest1_text
import org.meshtastic.core.resources.nexus_tier_preset_madtest2
import org.meshtastic.core.resources.nexus_tier_preset_madtest2_text
import org.meshtastic.core.resources.nexus_tier_preset_madtest3
import org.meshtastic.core.resources.nexus_tier_preset_madtest3_text
import org.meshtastic.core.resources.nexus_tier_preset_madtest4
import org.meshtastic.core.resources.nexus_tier_preset_madtest4_text
import org.meshtastic.core.resources.nexus_tier_presets
import org.meshtastic.core.resources.nexus_tier_proto_double
import org.meshtastic.core.resources.nexus_tier_proto_meshcore
import org.meshtastic.core.resources.nexus_tier_proto_meshtastic
import org.meshtastic.core.resources.nexus_tier_proto_rnode
import org.meshtastic.core.resources.nexus_tier_proto_triple
import org.meshtastic.core.resources.nexus_tier_proto_unknown
import org.meshtastic.core.resources.nexus_tier_read
import org.meshtastic.core.resources.nexus_tier_side
import org.meshtastic.core.resources.nexus_tier_state_off
import org.meshtastic.core.resources.nexus_tier_state_on
import org.meshtastic.core.resources.nexus_tier_tap_hint
import org.meshtastic.core.resources.nexus_tier_turn_off
import org.meshtastic.core.resources.nexus_tier_turn_off_text
import org.meshtastic.core.resources.nexus_tier_tx
import org.meshtastic.core.resources.nexus_tier_verdict_bad
import org.meshtastic.core.resources.nexus_tier_verdict_ok
import org.meshtastic.core.resources.nexus_tier_warn_clear
import org.meshtastic.core.resources.nexus_tier_warn_off
import org.meshtastic.core.resources.nexus_tier_warn_preset
import org.meshtastic.core.ui.icon.Add
import org.meshtastic.core.ui.icon.ExpandLess
import org.meshtastic.core.ui.icon.ExpandMore
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Refresh
import org.meshtastic.feature.node.component.NexusRepliesSection
import org.meshtastic.feature.node.model.NEXUS_TIER_MAX_SIDES
import org.meshtastic.feature.node.model.NexusTierAnswer
import org.meshtastic.feature.node.model.NexusTierCommands
import org.meshtastic.feature.node.model.NexusTierDetector
import org.meshtastic.feature.node.model.NexusTierPreset
import org.meshtastic.feature.node.model.NexusTierProtocol
import org.meshtastic.feature.node.model.NexusTierReading
import org.meshtastic.feature.node.model.NexusTierStatus
import org.meshtastic.feature.node.model.formatNexusSyncword

internal val NexusTierProtocol?.labelRes: StringResource
    get() =
        when (this) {
            NexusTierProtocol.MESHTASTIC -> Res.string.nexus_tier_proto_meshtastic
            NexusTierProtocol.RNODE -> Res.string.nexus_tier_proto_rnode
            NexusTierProtocol.MESHCORE -> Res.string.nexus_tier_proto_meshcore
            NexusTierProtocol.DOUBLESHARED -> Res.string.nexus_tier_proto_double
            NexusTierProtocol.TRIPLESHARED -> Res.string.nexus_tier_proto_triple
            null -> Res.string.nexus_tier_proto_unknown
        }

private val NexusTierPreset.titleRes: StringResource
    get() =
        when (this) {
            NexusTierPreset.MADRID -> Res.string.nexus_tier_preset_madrid
            NexusTierPreset.CATALONIA -> Res.string.nexus_tier_preset_cat
            NexusTierPreset.EU868 -> Res.string.nexus_tier_preset_eu868
            NexusTierPreset.MADTEST1 -> Res.string.nexus_tier_preset_madtest1
            NexusTierPreset.MADTEST2 -> Res.string.nexus_tier_preset_madtest2
            NexusTierPreset.MADTEST3 -> Res.string.nexus_tier_preset_madtest3
            NexusTierPreset.MADTEST4 -> Res.string.nexus_tier_preset_madtest4
        }

private val NexusTierPreset.textRes: StringResource
    get() =
        when (this) {
            NexusTierPreset.MADRID -> Res.string.nexus_tier_preset_madrid_text
            NexusTierPreset.CATALONIA -> Res.string.nexus_tier_preset_cat_text
            NexusTierPreset.EU868 -> Res.string.nexus_tier_preset_eu868_text
            NexusTierPreset.MADTEST1 -> Res.string.nexus_tier_preset_madtest1_text
            NexusTierPreset.MADTEST2 -> Res.string.nexus_tier_preset_madtest2_text
            NexusTierPreset.MADTEST3 -> Res.string.nexus_tier_preset_madtest3_text
            NexusTierPreset.MADTEST4 -> Res.string.nexus_tier_preset_madtest4_text
        }

/**
 * The tier screen. The table is the editor: each detector is a row, and tapping a row opens its form underneath. When
 * one node answered, the table is that node's; when several did (a group, everyone) each node's table is shown to read
 * and the editable one starts blank. [onRead] sends a read-only command at once; [onCommand] is for everything that
 * changes the node and goes through the confirmation.
 */
internal fun LazyListScope.nexusTierItems(
    state: NexusConfigUiState,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val reference = state.tierReference
    val ready = state.target.isReady
    if (reference == null) {
        items(state.tier, key = { "tier-${it.senderNum}" }) { reading -> TierReadingCard(reading) }
    }
    item(key = "tier-table") {
        TierTableCard(
            reading = state.tier.singleOrNull().takeIf { reference != null },
            reference = reference,
            ready = ready,
            onRead = { onRead(NexusTierCommands.STATUS) },
            onCommand = onCommand,
        )
    }
    item(key = "tier-tx") { NexusTierTransmitCard(reference, state.tierOverrides, ready, onRead, onCommand) }
    if (reference != null && reference.extended && reference.enabled) {
        item(key = "tier-mctx") { NexusTierMeshCoreCard(reference, ready, onCommand) }
        item(key = "tier-relay") { NexusTierRelayCard(reference, ready, onCommand) }
    }
    item(key = "tier-presets") {
        TierPresetsCard(oxiMesh = reference?.extended == true, ready = ready, onCommand = onCommand)
    }
    item(key = "tier-whole") { TierWholeTableCard(ready = ready, onCommand = onCommand) }
    if (state.exchanges.isNotEmpty()) item(key = "tier-replies") { NexusRepliesSection(state.exchanges) }
}

@Composable
private fun StatePill(enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    NexusPill(
        text = stringResource(if (enabled) Res.string.nexus_tier_state_on else Res.string.nexus_tier_state_off),
        container = if (enabled) scheme.primary else scheme.surfaceVariant,
        content = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
    )
}

/** What the firmware's own check said about the table: valid, or its reason in red; and whether the reply was cut. */
@Composable
private fun VerdictLine(status: NexusTierStatus) {
    if (status.cut) NexusNote(stringResource(Res.string.nexus_tier_cut), error = true)
    val verdict = status.verdict ?: return
    Text(
        text =
        if (status.valid) {
            "✓ " + stringResource(Res.string.nexus_tier_verdict_ok)
        } else {
            stringResource(Res.string.nexus_tier_verdict_bad, verdict)
        },
        style = MaterialTheme.typography.labelMedium,
        color = if (status.valid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
    )
}

/** The editable table: main and three side rows, one of them open at a time. */
@Composable
private fun TierTableCard(
    reading: NexusTierReading?,
    reference: NexusTierStatus?,
    ready: Boolean,
    onRead: () -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    var open by rememberSaveable { mutableIntStateOf(NONE_OPEN) }
    NexusConfigCard(
        title = reading?.senderName ?: stringResource(Res.string.nexus_tier_detectors),
        trailing = { reference?.let { StatePill(it.enabled) } },
    ) {
        NexusNote(stringResource(if (reference == null) Res.string.nexus_tier_none else Res.string.nexus_tier_tap_hint))
        Column {
            for (slot in 0..NEXUS_TIER_MAX_SIDES) {
                if (slot > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TierRow(
                    label =
                    if (slot == 0) {
                        stringResource(Res.string.nexus_tier_main)
                    } else {
                        stringResource(Res.string.nexus_tier_side, slot)
                    },
                    detector = if (slot == 0) reference?.main else reference?.sides?.getOrNull(slot - 1),
                    transmits = if (slot == 0) reference?.txOnMain == true else reference?.txSlot == slot,
                    known = reference != null,
                    expanded = open == slot,
                    onClick = { open = if (open == slot) NONE_OPEN else slot },
                )
                AnimatedVisibility(visible = open == slot) {
                    if (slot == 0) {
                        NexusTierMainForm(reference, ready, onCommand)
                    } else {
                        NexusTierSideForm(slot, reference, ready, onCommand)
                    }
                }
            }
        }
        reference?.let { VerdictLine(it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = reading?.let { DateFormatter.formatDateTime(it.time) }.orEmpty(),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = onRead, enabled = ready) {
                Icon(MeshtasticIcons.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(Res.string.nexus_tier_read), modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** A node's table to look at, for when several nodes answered or the node has no such radio. */
@Composable
private fun TierReadingCard(reading: NexusTierReading) {
    val status = (reading.answer as? NexusTierAnswer.Table)?.status
    NexusConfigCard(title = reading.senderName, trailing = { status?.let { StatePill(it.enabled) } }) {
        if (status == null) {
            NexusNote(stringResource(Res.string.nexus_tier_no_radio), error = true)
        } else {
            Column {
                TierRow(stringResource(Res.string.nexus_tier_main), status.main, status.txOnMain, known = true)
                status.sides.forEachIndexed { index, side ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TierRow(
                        label = stringResource(Res.string.nexus_tier_side, index + 1),
                        detector = side,
                        transmits = status.txSlot == index + 1,
                        known = true,
                    )
                }
            }
            VerdictLine(status)
        }
        Text(
            text = DateFormatter.formatDateTime(reading.time),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
@ReadOnlyComposable
private fun protocolColors(protocol: NexusTierProtocol?): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (protocol) {
        NexusTierProtocol.MESHTASTIC -> scheme.primaryContainer to scheme.onPrimaryContainer

        NexusTierProtocol.RNODE -> scheme.tertiaryContainer to scheme.onTertiaryContainer

        NexusTierProtocol.MESHCORE -> scheme.secondaryContainer to scheme.onSecondaryContainer

        NexusTierProtocol.DOUBLESHARED,
        NexusTierProtocol.TRIPLESHARED,
        -> scheme.inverseSurface to scheme.inverseOnSurface

        null -> scheme.errorContainer to scheme.onErrorContainer
    }
}

/**
 * One detector: where, which spreading factor, what it carries, its syncword and the Meshtastic TX mark. A row without
 * a detector says whether the slot is empty or just not read yet ([known]). With [onClick] the row opens its form.
 */
@Composable
private fun TierRow(
    label: String,
    detector: NexusTierDetector?,
    transmits: Boolean,
    known: Boolean,
    expanded: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, modifier = Modifier.width(LABEL_WIDTH.dp), style = MaterialTheme.typography.labelLarge)
        if (detector == null) {
            Text(
                text = stringResource(if (known) Res.string.nexus_tier_empty else Res.string.nexus_tier_not_read),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        } else {
            TierDetector(detector, transmits, Modifier.weight(1f))
        }
        if (onClick != null) {
            Icon(
                imageVector =
                when {
                    expanded -> MeshtasticIcons.ExpandLess
                    detector == null && known -> MeshtasticIcons.Add
                    else -> MeshtasticIcons.ExpandMore
                },
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
            )
        }
    }
}

/** What a detector listens for, and under it the coding rate and power of its own, when it has them. */
@Composable
private fun TierDetector(detector: NexusTierDetector, transmits: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = protocolColors(detector.protocol)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusPill("SF${detector.spreadingFactor}", scheme.surfaceVariant, scheme.onSurfaceVariant)
            NexusPill(
                stringResource(detector.protocol.labelRes),
                container,
                content,
                Modifier.weight(1f, fill = false),
            )
            Text(
                formatNexusSyncword(detector.syncword),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = scheme.onSurfaceVariant,
            )
            if (transmits) NexusPill(stringResource(Res.string.nexus_tier_tx), scheme.error, scheme.onError)
        }
        val own = listOfNotNull(detector.codingRate?.let { "CR$it" }, detector.powerDbm?.let { "$it dBm" })
        if (own.isNotEmpty()) NexusNote(own.joinToString(" · "))
    }
}

/** [oxiMesh] adds the presets only that firmware has. */
@Composable
private fun TierPresetsCard(oxiMesh: Boolean, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val warning = stringResource(Res.string.nexus_tier_warn_preset)
    NexusConfigCard(title = stringResource(Res.string.nexus_tier_presets)) {
        NexusTierPreset.entries
            .filter { oxiMesh || !it.oxiMeshOnly }
            .forEachIndexed { index, preset ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(preset.titleRes), style = MaterialTheme.typography.titleSmall)
                        NexusNote(stringResource(preset.textRes))
                    }
                    FilledTonalButton(
                        onClick = { onCommand(NexusPendingCommand(preset.command, listOf(warning))) },
                        enabled = ready,
                    ) {
                        Text(stringResource(Res.string.nexus_tier_load))
                    }
                }
            }
    }
}

/** Turning the side detectors off, and erasing the table: rare and not undone by a tap, so they sit last and in red. */
@Composable
private fun TierWholeTableCard(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val offWarning = stringResource(Res.string.nexus_tier_warn_off)
    val clearWarning = stringResource(Res.string.nexus_tier_warn_clear)
    NexusConfigCard(title = stringResource(Res.string.nexus_tier_actions)) {
        WholeTableRow(
            title = stringResource(Res.string.nexus_tier_turn_off),
            text = stringResource(Res.string.nexus_tier_turn_off_text),
            enabled = ready,
            onClick = { onCommand(NexusPendingCommand(NexusTierCommands.OFF, listOf(offWarning))) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        WholeTableRow(
            title = stringResource(Res.string.nexus_tier_clear),
            text = stringResource(Res.string.nexus_tier_clear_text),
            enabled = ready,
            onClick = { onCommand(NexusPendingCommand(NexusTierCommands.CLEAR, listOf(clearWarning))) },
        )
    }
}

@Composable
private fun WholeTableRow(title: String, text: String, enabled: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NexusNote(text, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onClick, enabled = enabled) {
            Text(title, color = if (enabled) MaterialTheme.colorScheme.error else Color.Unspecified)
        }
    }
}

private const val LABEL_WIDTH = 52
private const val NONE_OPEN = -1
