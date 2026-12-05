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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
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
import org.meshtastic.core.resources.nexus_config_current
import org.meshtastic.core.resources.nexus_config_current_none
import org.meshtastic.core.resources.nexus_config_dropped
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
internal fun MaskSummary(base: Long?, draft: Long, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text =
            if (base == null) {
                stringResource(Res.string.nexus_config_current_none)
            } else {
                stringResource(Res.string.nexus_config_current, formatNexusMask(base))
            },
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(Res.string.nexus_config_new, formatNexusMask(draft)),
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** One switch per bit, under a heading per group. Bits that differ from what was read are shown in bold. */
internal fun LazyListScope.maskBitItems(
    kind: NexusMaskKind,
    base: Long?,
    draft: Long,
    dropCounts: Map<String, Long>,
    onToggle: (Int, Boolean) -> Unit,
) {
    kind
        .bitsFor((base ?: 0L) or draft)
        .groupBy { it.group }
        .forEach { (group, bits) ->
            item(key = "group-${group.name}") {
                Column {
                    Text(text = stringResource(group.labelRes), style = MaterialTheme.typography.titleSmall)
                    if (group == NexusBitGroup.UNKNOWN) {
                        Text(
                            text = stringResource(Res.string.nexus_config_unknown_kept),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            items(bits, key = { "bit-${it.bit}" }) { bit ->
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

@Composable
private fun MaskBitRow(bit: NexusMaskBit, on: Boolean, changed: Boolean, dropped: Long?, onToggle: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (bit.risky) "⚠️ ${bit.name}" else bit.name,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (changed) FontWeight.Bold else FontWeight.Normal,
                color = if (bit.risky && on) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (dropped != null) {
                Text(
                    text = stringResource(Res.string.nexus_config_dropped, dropped.toString()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = on, onCheckedChange = onToggle)
    }
}
