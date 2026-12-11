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
package org.meshtastic.feature.node.jencore.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.CompanionChannel
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.close
import org.meshtastic.core.resources.companion_hash_size
import org.meshtastic.core.resources.companion_hash_size_bytes
import org.meshtastic.core.resources.companion_region
import org.meshtastic.core.resources.companion_region_channel
import org.meshtastic.core.resources.companion_region_custom
import org.meshtastic.core.resources.companion_region_default
import org.meshtastic.core.resources.companion_region_hint
import org.meshtastic.core.resources.companion_region_none
import org.meshtastic.core.resources.companion_region_use

private val HASH_SIZES = listOf(1, 2, 3)

/** Bytes each repeater adds to the path of our floods. */
@Composable
internal fun HashSizeRow(size: Int, onSize: (Int) -> Unit) {
    Column {
        Text(stringResource(Res.string.companion_hash_size), style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            HASH_SIZES.forEachIndexed { index, bytes ->
                SegmentedButton(
                    selected = bytes == size,
                    onClick = { onSize(bytes) },
                    shape = SegmentedButtonDefaults.itemShape(index, HASH_SIZES.size),
                    label = { Text(stringResource(Res.string.companion_hash_size_bytes, bytes)) },
                )
            }
        }
    }
}

/**
 * Picks a region: none, one of [regions], or a typed one. With [defaultRegion] given (a channel), "default" is offered
 * too and means "whatever the Me tab says"; [CompanionChannel.NO_REGION] then means none.
 */
@Composable
internal fun RegionChoice(
    current: String?,
    regions: List<String>,
    onPick: (String?) -> Unit,
    channel: Boolean = false,
    defaultRegion: String? = null,
) {
    var custom by remember { mutableStateOf("") }
    val none = if (channel) CompanionChannel.NO_REGION else null
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.companion_region), style = MaterialTheme.typography.labelLarge)
        Text(
            stringResource(Res.string.companion_region_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (channel) {
                FilterChip(
                    selected = current == null,
                    onClick = { onPick(null) },
                    label = {
                        Text(
                            stringResource(
                                Res.string.companion_region_default,
                                defaultRegion ?: stringResource(Res.string.companion_region_none),
                            ),
                        )
                    },
                )
            }
            FilterChip(
                selected = current == none,
                onClick = { onPick(none) },
                label = { Text(stringResource(Res.string.companion_region_none)) },
            )
            (regions + listOfNotNull(current?.takeIf { it.isNotBlank() && it !in regions })).forEach { name ->
                FilterChip(selected = current == name, onClick = { onPick(name) }, label = { Text(name) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = custom,
                onValueChange = { custom = it.trim() },
                label = { Text(stringResource(Res.string.companion_region_custom)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    onPick(if (custom.startsWith("#")) custom else "#$custom")
                    custom = ""
                },
                enabled = custom.trimStart('#').isNotEmpty(),
            ) {
                Text(stringResource(Res.string.companion_region_use))
            }
        }
    }
}

/** The region a channel's messages go to, as a button that opens the choice. */
@Composable
internal fun ChannelRegionButton(
    channel: CompanionChannel,
    defaultRegion: String?,
    regions: List<String>,
    onPick: (String?) -> Unit,
) {
    RegionButton(channel.name, channel.regionScope, defaultRegion, regions, onPick)
}

/**
 * The region a channel's or contact's floods go to, as a button that opens the choice. [scope] null follows
 * [defaultRegion]; [CompanionChannel.NO_REGION] is none.
 */
@Composable
internal fun RegionButton(
    title: String,
    scope: String?,
    defaultRegion: String?,
    regions: List<String>,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val shown =
        when (scope) {
            null ->
                stringResource(
                    Res.string.companion_region_default,
                    defaultRegion ?: stringResource(Res.string.companion_region_none),
                )

            CompanionChannel.NO_REGION -> stringResource(Res.string.companion_region_none)

            else -> scope
        }
    TextButton(onClick = { open = true }, modifier = modifier) {
        Text(stringResource(Res.string.companion_region_channel, shown))
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            RegionChoice(
                current = scope,
                regions = regions,
                onPick = {
                    onPick(it)
                    open = false
                },
                channel = true,
                defaultRegion = defaultRegion,
            )
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(Res.string.close)) } },
    )
}
