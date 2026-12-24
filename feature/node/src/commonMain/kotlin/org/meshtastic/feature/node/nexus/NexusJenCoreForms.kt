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
@file:OptIn(ExperimentalLayoutApi::class)

package org.meshtastic.feature.node.nexus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_jc_advert_flood
import org.meshtastic.core.resources.nexus_jc_advert_local
import org.meshtastic.core.resources.nexus_jc_advert_now_flood
import org.meshtastic.core.resources.nexus_jc_advert_now_local
import org.meshtastic.core.resources.nexus_jc_advert_tag
import org.meshtastic.core.resources.nexus_jc_advert_tag_now
import org.meshtastic.core.resources.nexus_jc_advert_tag_read
import org.meshtastic.core.resources.nexus_jc_advert_tag_text
import org.meshtastic.core.resources.nexus_jc_advert_text
import org.meshtastic.core.resources.nexus_jc_advert_type
import org.meshtastic.core.resources.nexus_jc_advert_type_auto
import org.meshtastic.core.resources.nexus_jc_advert_type_companion
import org.meshtastic.core.resources.nexus_jc_advert_type_repeater
import org.meshtastic.core.resources.nexus_jc_advert_type_text
import org.meshtastic.core.resources.nexus_jc_adverts
import org.meshtastic.core.resources.nexus_jc_channel_name
import org.meshtastic.core.resources.nexus_jc_channels
import org.meshtastic.core.resources.nexus_jc_channels_seed
import org.meshtastic.core.resources.nexus_jc_channels_text
import org.meshtastic.core.resources.nexus_jc_flood
import org.meshtastic.core.resources.nexus_jc_flood_advert
import org.meshtastic.core.resources.nexus_jc_flood_general
import org.meshtastic.core.resources.nexus_jc_flood_text
import org.meshtastic.core.resources.nexus_jc_flood_unscoped
import org.meshtastic.core.resources.nexus_jc_identity
import org.meshtastic.core.resources.nexus_jc_identity_line
import org.meshtastic.core.resources.nexus_jc_identity_read
import org.meshtastic.core.resources.nexus_jc_key
import org.meshtastic.core.resources.nexus_jc_name
import org.meshtastic.core.resources.nexus_jc_name_owner
import org.meshtastic.core.resources.nexus_jc_name_text
import org.meshtastic.core.resources.nexus_jc_path_size
import org.meshtastic.core.resources.nexus_jc_path_size_text
import org.meshtastic.core.resources.nexus_jc_paths
import org.meshtastic.core.resources.nexus_jc_read
import org.meshtastic.core.resources.nexus_jc_region_add
import org.meshtastic.core.resources.nexus_jc_region_home
import org.meshtastic.core.resources.nexus_jc_region_make_home
import org.meshtastic.core.resources.nexus_jc_region_name
import org.meshtastic.core.resources.nexus_jc_region_remove
import org.meshtastic.core.resources.nexus_jc_regions
import org.meshtastic.core.resources.nexus_jc_regions_none
import org.meshtastic.core.resources.nexus_jc_regions_not_read
import org.meshtastic.core.resources.nexus_jc_regions_off
import org.meshtastic.core.resources.nexus_jc_regions_read
import org.meshtastic.core.resources.nexus_jc_regions_text
import org.meshtastic.core.resources.nexus_jc_set
import org.meshtastic.core.resources.nexus_jc_unscoped
import org.meshtastic.core.resources.nexus_jc_unscoped_text
import org.meshtastic.core.resources.nexus_jc_warn_regions_off
import org.meshtastic.core.ui.icon.Close
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.feature.node.model.JENCORE_MAX_ADVERT_MINUTES
import org.meshtastic.feature.node.model.JENCORE_MAX_FLOOD
import org.meshtastic.feature.node.model.JENCORE_MAX_REGIONS
import org.meshtastic.feature.node.model.JENCORE_PATH_SIZES
import org.meshtastic.feature.node.model.JenCoreAdvertType
import org.meshtastic.feature.node.model.JenCoreCommands
import org.meshtastic.feature.node.model.JenCoreFloodLimits
import org.meshtastic.feature.node.model.JenCoreIdentity
import org.meshtastic.feature.node.model.JenCoreReading
import org.meshtastic.feature.node.model.JenCoreRegions
import org.meshtastic.feature.node.model.jenCoreAdvertNameOrNull
import org.meshtastic.feature.node.model.jenCoreRegionNameOrNull

/** A field for a whole number; anything that is not a digit is not taken. */
@Composable
private fun NumberField(value: String, label: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter(Char::isDigit).take(NUMBER_LENGTH)) },
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun SubTitle(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge)
}

/** The path hash size and the flood hop limits. [onRead] sends at once; [onCommand] may ask first. */
@Composable
internal fun JenCorePathsCard(
    state: NexusJenCoreUiState,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    NexusConfigCard(title = stringResource(Res.string.nexus_jc_paths)) {
        SubTitle(stringResource(Res.string.nexus_jc_path_size))
        NexusNote(stringResource(Res.string.nexus_jc_path_size_text))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (bytes in JENCORE_PATH_SIZES) {
                FilterChip(
                    selected = state.status?.pathBytes == bytes,
                    onClick = { onCommand(NexusPendingCommand(JenCoreCommands.pathSize(bytes))) },
                    enabled = ready,
                    label = { Text("$bytes B") },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        FloodForm(known = state.flood?.value, ready = ready, onRead = onRead, onCommand = onCommand)
    }
}

@Composable
private fun FloodForm(
    known: JenCoreFloodLimits?,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    var general by rememberSaveable(known) { mutableStateOf((known?.general ?: DEFAULT_FLOOD).toString()) }
    var unscoped by rememberSaveable(known) { mutableStateOf((known?.unscoped ?: DEFAULT_FLOOD).toString()) }
    var advert by rememberSaveable(known) { mutableStateOf((known?.advert ?: DEFAULT_ADVERT_FLOOD).toString()) }
    val limits =
        listOf(general, unscoped, advert)
            .map { it.toIntOrNull()?.takeIf { hops -> hops in 1..JENCORE_MAX_FLOOD } }
            .takeIf { values -> values.none { it == null } }
            ?.filterNotNull()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubTitle(stringResource(Res.string.nexus_jc_flood))
        NexusNote(stringResource(Res.string.nexus_jc_flood_text))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(
                general,
                stringResource(Res.string.nexus_jc_flood_general),
                { general = it },
                Modifier.weight(1f),
            )
            NumberField(
                unscoped,
                stringResource(Res.string.nexus_jc_flood_unscoped),
                { unscoped = it },
                Modifier.weight(1f),
            )
            NumberField(advert, stringResource(Res.string.nexus_jc_flood_advert), { advert = it }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    limits?.let {
                        onCommand(
                            NexusPendingCommand(JenCoreCommands.floodMax(JenCoreFloodLimits(it[0], it[1], it[2]))),
                        )
                    }
                },
                enabled = ready && limits != null,
            ) {
                Text(stringResource(Res.string.nexus_jc_set))
            }
            OutlinedButton(onClick = { onRead(JenCoreCommands.FLOOD) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_read))
            }
        }
    }
}

/** How often the node adverts on its own, an advert right now, and what its adverts say it is. */
@Composable
internal fun JenCoreAdvertsCard(
    state: NexusJenCoreUiState,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val status = state.status
    var local by
        rememberSaveable(status?.advertLocalMinutes) {
            mutableStateOf((status?.advertLocalMinutes ?: 0).toString())
        }
    var flood by
        rememberSaveable(status?.advertFloodMinutes) {
            mutableStateOf((status?.advertFloodMinutes ?: 0).toString())
        }
    val minutes =
        listOf(local, flood).mapNotNull { it.toIntOrNull()?.takeIf { m -> m in 0..JENCORE_MAX_ADVERT_MINUTES } }
    NexusConfigCard(title = stringResource(Res.string.nexus_jc_adverts)) {
        NexusNote(stringResource(Res.string.nexus_jc_advert_text))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NumberField(local, stringResource(Res.string.nexus_jc_advert_local), { local = it }, Modifier.weight(1f))
            NumberField(flood, stringResource(Res.string.nexus_jc_advert_flood), { flood = it }, Modifier.weight(1f))
            Button(
                onClick = { onCommand(NexusPendingCommand(JenCoreCommands.advertInterval(minutes[0], minutes[1]))) },
                enabled = ready && minutes.size == 2,
            ) {
                Text(stringResource(Res.string.nexus_jc_set))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onCommand(NexusPendingCommand(JenCoreCommands.advertNow(flood = false))) },
                enabled = ready,
            ) {
                Text(stringResource(Res.string.nexus_jc_advert_now_local))
            }
            OutlinedButton(
                onClick = { onCommand(NexusPendingCommand(JenCoreCommands.advertNow(flood = true))) },
                enabled = ready,
            ) {
                Text(stringResource(Res.string.nexus_jc_advert_now_flood))
            }
        }
        // Nexus answers neither; its status, once read, has no bridge field.
        if (status == null || status.bridge != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AdvertContents(state, ready, onRead, onCommand)
        }
    }
}

/** OxiMesh's two settings for what an advert carries: the node type and the firmware tag. */
@Composable
private fun AdvertContents(
    state: NexusJenCoreUiState,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.nexus_jc_advert_type),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            TextButton(onClick = { onRead(JenCoreCommands.ADVERT_TYPE) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_read))
            }
        }
        NexusNote(stringResource(Res.string.nexus_jc_advert_type_text))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            JenCoreAdvertType.entries.forEach { type ->
                FilterChip(
                    selected = state.advertType?.value == type,
                    onClick = { onCommand(NexusPendingCommand(JenCoreCommands.advertType(type))) },
                    enabled = ready,
                    label = { Text(stringResource(type.labelRes)) },
                )
            }
        }
        val tag = state.advertTag?.value
        ToggleRow(
            title = stringResource(Res.string.nexus_jc_advert_tag),
            text = stringResource(Res.string.nexus_jc_advert_tag_text),
            state = tag?.on,
            enabled = ready,
        ) {
            onCommand(NexusPendingCommand(JenCoreCommands.advertTag(it)))
        }
        tag?.firmware?.let { NexusNote(stringResource(Res.string.nexus_jc_advert_tag_now, it)) }
        if (tag == null) {
            TextButton(onClick = { onRead(JenCoreCommands.ADVERT_TAG) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_advert_tag_read))
            }
        }
    }
}

private val JenCoreAdvertType.labelRes: StringResource
    get() =
        when (this) {
            JenCoreAdvertType.AUTO -> Res.string.nexus_jc_advert_type_auto
            JenCoreAdvertType.COMPANION -> Res.string.nexus_jc_advert_type_companion
            JenCoreAdvertType.REPEATER -> Res.string.nexus_jc_advert_type_repeater
        }

/** The region names, which one is home, plain floods, and the way to add, remove or drop them all. */
@Composable
internal fun JenCoreRegionsCard(
    reading: JenCoreReading<JenCoreRegions>?,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    val regions = reading?.value
    val offWarning = stringResource(Res.string.nexus_jc_warn_regions_off)
    NexusConfigCard(
        title = stringResource(Res.string.nexus_jc_regions),
        trailing = {
            TextButton(onClick = { onRead(JenCoreCommands.REGIONS) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_regions_read))
            }
        },
    ) {
        NexusNote(stringResource(Res.string.nexus_jc_regions_text))
        when {
            regions == null -> NexusNote(stringResource(Res.string.nexus_jc_regions_not_read))
            regions.names.isEmpty() -> NexusNote(stringResource(Res.string.nexus_jc_regions_none))
            else -> RegionRows(regions, ready, onCommand)
        }
        RegionAddForm(full = (regions?.names?.size ?: 0) >= JENCORE_MAX_REGIONS, ready = ready, onCommand = onCommand)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ToggleRow(
            title = stringResource(Res.string.nexus_jc_unscoped),
            text = stringResource(Res.string.nexus_jc_unscoped_text),
            state = regions?.unscoped,
            enabled = ready,
        ) {
            onCommand(NexusPendingCommand(JenCoreCommands.unscoped(it)))
        }
        TextButton(
            onClick = { onCommand(NexusPendingCommand(JenCoreCommands.REGIONS_OFF, listOf(offWarning))) },
            enabled = ready,
        ) {
            Text(stringResource(Res.string.nexus_jc_regions_off), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun RegionRows(regions: JenCoreRegions, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column {
        regions.names.forEachIndexed { index, name ->
            if (index > 0) HorizontalDivider(color = scheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("#$name", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                if (name == regions.home) {
                    NexusPill(stringResource(Res.string.nexus_jc_region_home), scheme.primary, scheme.onPrimary)
                } else {
                    TextButton(
                        onClick = { onCommand(NexusPendingCommand(JenCoreCommands.regionHome(name))) },
                        enabled = ready,
                    ) {
                        Text(stringResource(Res.string.nexus_jc_region_make_home))
                    }
                }
                IconButton(
                    onClick = { onCommand(NexusPendingCommand(JenCoreCommands.regionDelete(name))) },
                    enabled = ready,
                ) {
                    Icon(
                        MeshtasticIcons.Close,
                        contentDescription = stringResource(Res.string.nexus_jc_region_remove, name),
                    )
                }
            }
        }
    }
}

@Composable
private fun RegionAddForm(full: Boolean, ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val valid = jenCoreRegionNameOrNull(name)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(NAME_LENGTH) },
            label = { Text(stringResource(Res.string.nexus_jc_region_name)) },
            prefix = { Text("#") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Button(
            onClick = {
                valid?.let { onCommand(NexusPendingCommand(JenCoreCommands.regionAdd(it))) }
                name = ""
            },
            enabled = ready && valid != null && !full,
        ) {
            Text(stringResource(Res.string.nexus_jc_region_add))
        }
    }
}

/** Who the node is on MeshCore, and the name its adverts carry. */
@Composable
internal fun JenCoreIdentityCard(
    reading: JenCoreReading<JenCoreIdentity>?,
    ready: Boolean,
    onRead: (String) -> Unit,
    onCommand: (NexusPendingCommand) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val valid = jenCoreAdvertNameOrNull(name)
    NexusConfigCard(
        title = stringResource(Res.string.nexus_jc_identity),
        trailing = {
            TextButton(onClick = { onRead(JenCoreCommands.IDENTITY) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_identity_read))
            }
        },
    ) {
        reading?.value?.let { IdentityBody(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SubTitle(stringResource(Res.string.nexus_jc_name))
        NexusNote(stringResource(Res.string.nexus_jc_name_text))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.replace("\n", " ") },
            isError = name.isNotBlank() && valid == null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { valid?.let { onCommand(NexusPendingCommand(JenCoreCommands.name(it))) } },
                enabled = ready && valid != null,
            ) {
                Text(stringResource(Res.string.nexus_jc_set))
            }
            OutlinedButton(onClick = { onCommand(NexusPendingCommand(JenCoreCommands.NAME_OFF)) }, enabled = ready) {
                Text(stringResource(Res.string.nexus_jc_name_owner))
            }
        }
    }
}

@Composable
private fun IdentityBody(identity: JenCoreIdentity) {
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(identity.name, style = MaterialTheme.typography.titleMedium)
            NexusNote(
                stringResource(
                    Res.string.nexus_jc_identity_line,
                    meshCoreNodeTypeName(identity.nodeType),
                    identity.id,
                ),
            )
            SubTitle(stringResource(Res.string.nexus_jc_key))
            Text(identity.publicKey, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

/** The `JC:` group channels: the three built-in ones, or one by name. */
@Composable
internal fun JenCoreChannelsCard(ready: Boolean, onCommand: (NexusPendingCommand) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val typed = name.trim()
    NexusConfigCard(title = stringResource(Res.string.nexus_jc_channels)) {
        NexusNote(stringResource(Res.string.nexus_jc_channels_text))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.filterNot(Char::isWhitespace).take(CHANNEL_LENGTH) },
                label = { Text(stringResource(Res.string.nexus_jc_channel_name)) },
                prefix = { Text("JC:") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    onCommand(NexusPendingCommand(JenCoreCommands.channelAdd(typed)))
                    name = ""
                },
                enabled = ready && typed.isNotEmpty() && typed != "#",
            ) {
                Text(stringResource(Res.string.nexus_jc_region_add))
            }
        }
        OutlinedButton(onClick = { onCommand(NexusPendingCommand(JenCoreCommands.CHANNELS_SEED)) }, enabled = ready) {
            Text(stringResource(Res.string.nexus_jc_channels_seed))
        }
    }
}

private const val NUMBER_LENGTH = 5
private const val NAME_LENGTH = 24
private const val CHANNEL_LENGTH = 8
private const val DEFAULT_FLOOD = 64
private const val DEFAULT_ADVERT_FLOOD = 8
