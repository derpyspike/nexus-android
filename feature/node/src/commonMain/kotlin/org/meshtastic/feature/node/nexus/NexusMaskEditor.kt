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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_bits_direct_messages
import org.meshtastic.core.resources.nexus_bits_features
import org.meshtastic.core.resources.nexus_bits_other
import org.meshtastic.core.resources.nexus_bits_ports
import org.meshtastic.core.resources.nexus_bits_position
import org.meshtastic.core.resources.nexus_bits_rate_limits
import org.meshtastic.core.resources.nexus_bits_requests
import org.meshtastic.core.resources.nexus_bits_telemetry
import org.meshtastic.core.resources.nexus_bits_traceroute
import org.meshtastic.core.resources.nexus_bits_unknown
import org.meshtastic.core.resources.nexus_config_bits_on
import org.meshtastic.core.resources.nexus_config_changed
import org.meshtastic.core.resources.nexus_config_changes
import org.meshtastic.core.resources.nexus_config_current
import org.meshtastic.core.resources.nexus_config_current_none
import org.meshtastic.core.resources.nexus_config_dropped
import org.meshtastic.core.resources.nexus_config_editing
import org.meshtastic.core.resources.nexus_config_new
import org.meshtastic.core.resources.nexus_config_unknown_kept
import org.meshtastic.feature.node.model.NexusBitGroup
import org.meshtastic.feature.node.model.NexusMaskBit
import org.meshtastic.feature.node.model.NexusMaskKind
import org.meshtastic.feature.node.model.formatNexusMask
import org.meshtastic.feature.node.model.hasBit

internal val NexusBitGroup.labelRes: StringResource
    get() =
        when (this) {
            NexusBitGroup.FEATURES -> Res.string.nexus_bits_features
            NexusBitGroup.PORTS -> Res.string.nexus_bits_ports
            NexusBitGroup.TRACEROUTE -> Res.string.nexus_bits_traceroute
            NexusBitGroup.REQUESTS -> Res.string.nexus_bits_requests
            NexusBitGroup.DIRECT_MESSAGES -> Res.string.nexus_bits_direct_messages
            NexusBitGroup.RATE_LIMITS -> Res.string.nexus_bits_rate_limits
            NexusBitGroup.TELEMETRY -> Res.string.nexus_bits_telemetry
            NexusBitGroup.POSITION -> Res.string.nexus_bits_position
            NexusBitGroup.OTHER -> Res.string.nexus_bits_other
            NexusBitGroup.UNKNOWN -> Res.string.nexus_bits_unknown
        }

/** The mask that was read and the mask the switches now describe, as the hex the firmware prints. */
@Composable
internal fun MaskSummary(base: Long?, draft: Long, changes: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    NexusConfigCard(
        title = stringResource(Res.string.nexus_config_editing),
        modifier = modifier,
        trailing = {
            NexusPill(
                text = stringResource(Res.string.nexus_config_changes, changes),
                container = if (changes > 0) scheme.primary else scheme.surfaceVariant,
                content = if (changes > 0) scheme.onPrimary else scheme.onSurfaceVariant,
            )
        },
    ) {
        Text(
            text =
            if (base == null) {
                stringResource(Res.string.nexus_config_current_none)
            } else {
                stringResource(Res.string.nexus_config_current, formatNexusMask(base))
            },
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            color = scheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(Res.string.nexus_config_new, formatNexusMask(draft)),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** The switches of [kind] whose name contains [query], grouped; every one when the query is blank. */
internal fun maskGroups(kind: NexusMaskKind, mask: Long, query: String): Map<NexusBitGroup, List<NexusMaskBit>> = kind
    .bitsFor(mask)
    .filter { query.isBlank() || it.name.contains(query.trim().replace(' ', '_'), ignoreCase = true) }
    .groupBy { it.group }

/**
 * One card per group, a switch per bit, with how many of the group are on. Bits that differ from what was read are
 * marked; a risky bit that is on is red.
 */
@Composable
internal fun MaskGroups(
    kind: NexusMaskKind,
    base: Long?,
    draft: Long,
    query: String,
    dropCounts: Map<String, Long>,
    onToggle: (Int, Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        maskGroups(kind, (base ?: 0L) or draft, query).forEach { (group, bits) ->
            NexusConfigCard(
                title = stringResource(group.labelRes),
                trailing = {
                    NexusPill(
                        stringResource(Res.string.nexus_config_bits_on, bits.count { draft.hasBit(it.bit) }, bits.size),
                        scheme.surfaceVariant,
                        scheme.onSurfaceVariant,
                    )
                },
            ) {
                if (group == NexusBitGroup.UNKNOWN) {
                    NexusNote(stringResource(Res.string.nexus_config_unknown_kept), error = true)
                }
                Column {
                    bits.forEachIndexed { index, bit ->
                        if (index > 0) HorizontalDivider(color = scheme.outlineVariant)
                        MaskBitRow(
                            bit = bit,
                            on = draft.hasBit(bit.bit),
                            changed = base != null && base.hasBit(bit.bit) != draft.hasBit(bit.bit),
                            dropped = dropCounts[bit.name],
                            onToggle = { onToggle(bit.bit, it) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaskBitRow(bit: NexusMaskBit, on: Boolean, changed: Boolean, dropped: Long?, onToggle: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (bit.risky) "⚠️ ${bit.name}" else bit.name,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (changed) FontWeight.Bold else FontWeight.Normal,
                color = if (bit.risky && on) scheme.error else scheme.onSurface,
            )
            if (dropped != null) {
                Text(
                    text = stringResource(Res.string.nexus_config_dropped, dropped.toString()),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        if (changed) NexusPill(stringResource(Res.string.nexus_config_changed), scheme.primary, scheme.onPrimary)
        Switch(checked = on, onCheckedChange = onToggle)
    }
}
