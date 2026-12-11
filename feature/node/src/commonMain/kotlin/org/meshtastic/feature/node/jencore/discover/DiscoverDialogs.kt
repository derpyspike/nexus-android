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
package org.meshtastic.feature.node.jencore.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import okio.ByteString
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.model.MESHCORE_KNOWN_REGIONS
import org.meshtastic.core.model.MeshCoreRegionHit
import org.meshtastic.core.model.MeshCoreRegionScan
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.close
import org.meshtastic.core.resources.jencore_discover_done
import org.meshtastic.core.resources.jencore_discover_heard_us
import org.meshtastic.core.resources.jencore_discover_listening
import org.meshtastic.core.resources.jencore_discover_none
import org.meshtastic.core.resources.jencore_discover_not_sent
import org.meshtastic.core.resources.jencore_discover_regions
import org.meshtastic.core.resources.jencore_discover_repeaters
import org.meshtastic.core.resources.jencore_discover_title
import org.meshtastic.core.resources.jencore_discover_trace
import org.meshtastic.core.resources.jencore_discover_we_heard
import org.meshtastic.core.resources.jencore_regions_built_in
import org.meshtastic.core.resources.jencore_regions_chance
import org.meshtastic.core.resources.jencore_regions_checked
import org.meshtastic.core.resources.jencore_regions_empty
import org.meshtastic.core.resources.jencore_regions_forget
import org.meshtastic.core.resources.jencore_regions_packets
import org.meshtastic.core.resources.jencore_regions_save
import org.meshtastic.core.resources.jencore_regions_save_hint
import org.meshtastic.core.resources.jencore_regions_saved_badge
import org.meshtastic.core.resources.jencore_regions_saved_title
import org.meshtastic.core.resources.jencore_regions_scanning
import org.meshtastic.core.resources.jencore_regions_skipped
import org.meshtastic.core.resources.jencore_regions_title
import org.meshtastic.core.resources.jencore_regions_try
import org.meshtastic.core.resources.jencore_regions_try_label
import org.meshtastic.core.resources.jencore_regions_unexplained
import org.meshtastic.core.resources.jencore_trace_path
import org.meshtastic.core.resources.jencore_trace_retry
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.ui.icon.Close
import org.meshtastic.core.ui.icon.MeshtasticIcons

/** The two discovery buttons above the contact list. */
@Composable
internal fun DiscoverRow(onRepeaters: () -> Unit, onRegions: () -> Unit, onTracePath: () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = onRepeaters) { Text(stringResource(Res.string.jencore_discover_repeaters)) }
        OutlinedButton(onClick = onRegions) { Text(stringResource(Res.string.jencore_discover_regions)) }
        OutlinedButton(onClick = onTracePath) { Text(stringResource(Res.string.jencore_trace_path)) }
    }
}

/** The repeaters that answered a discovery request, best heard first, each with a trace button. */
@Composable
internal fun RepeaterDiscoveryDialog(
    discovery: RepeaterDiscovery,
    contacts: List<RawTunnelContact>,
    onAgain: () -> Unit,
    onTrace: (title: String, publicKey: ByteString) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.jencore_discover_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = MAX_HEIGHT.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DiscoveryStateLine(discovery)
                discovery.found
                    .sortedByDescending { it.snrHere ?: Float.NEGATIVE_INFINITY }
                    .forEach { repeater ->
                        val name = contacts.firstOrNull { it.publicKey == repeater.publicKey }?.name
                        val title = name ?: repeater.publicKey.substring(0, KEY_PREVIEW).hex()
                        RepeaterRow(repeater, name, onTrace = { onTrace(title, repeater.publicKey) })
                    }
            }
        },
        confirmButton = {
            if (discovery.state != DiscoverState.LISTENING) {
                TextButton(onClick = onAgain) { Text(stringResource(Res.string.jencore_trace_retry)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}

@Composable
private fun DiscoveryStateLine(discovery: RepeaterDiscovery) {
    val (text, error) =
        when (discovery.state) {
            DiscoverState.LISTENING -> stringResource(Res.string.jencore_discover_listening) to false

            DiscoverState.NOT_SENT -> stringResource(Res.string.jencore_discover_not_sent) to true

            DiscoverState.DONE ->
                if (discovery.found.isEmpty()) {
                    stringResource(Res.string.jencore_discover_none) to true
                } else {
                    stringResource(Res.string.jencore_discover_done, discovery.found.size) to false
                }
        }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (discovery.state == DiscoverState.LISTENING) CircularProgressIndicator(modifier = Modifier.size(18.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RepeaterRow(repeater: DiscoveredRepeater, name: String?, onTrace: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            if (name != null) {
                Text(text = name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            }
            Text(
                text = repeater.publicKey.substring(0, KEY_PREVIEW).hex(),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
            val heard =
                listOfNotNull(
                    stringResource(Res.string.jencore_discover_heard_us, MetricFormatter.snr(repeater.snrThere)),
                    repeater.snrHere?.let {
                        stringResource(Res.string.jencore_discover_we_heard, MetricFormatter.snr(it))
                    },
                    repeater.rssiHere?.let { "${stringResource(Res.string.rssi)} ${MetricFormatter.rssi(it)}" },
                )
            Text(
                text = heard.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onTrace) { Text(stringResource(Res.string.jencore_discover_trace)) }
    }
}

/** What a region scan found, a field to try a name, and the saved regions. Saving needs the button here. */
@Suppress("LongParameterList")
@Composable
internal fun RegionScanDialog(
    state: RegionScanState,
    saved: List<String>,
    onTry: (String) -> Unit,
    onSave: (List<String>) -> Unit,
    onForget: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val builtIn = MESHCORE_KNOWN_REGIONS.map { it.name }.toSet()
    val toSave =
        state.result?.hits.orEmpty().filter { it.likely && it.name !in saved && it.name !in builtIn }.map { it.name }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.jencore_regions_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = MAX_HEIGHT.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.running) ScanningLine()
                state.result?.let { ScanResult(it, saved, builtIn) }
                TryNameField(enabled = !state.running, onTry = onTry)
                SavedRegions(saved, onForget)
                Text(
                    text = stringResource(Res.string.jencore_regions_save_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(toSave) }, enabled = toSave.isNotEmpty() && !state.running) {
                Text(stringResource(Res.string.jencore_regions_save, toSave.size))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}

@Composable
private fun ScanningLine() {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp))
        Text(text = stringResource(Res.string.jencore_regions_scanning), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ScanResult(result: MeshCoreRegionScan, saved: List<String>, builtIn: Set<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (result.scopedPackets == 0) {
            Text(text = stringResource(Res.string.jencore_regions_empty), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Text(
            text = stringResource(Res.string.jencore_regions_checked, result.scopedPackets),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        result.hits.forEach { hit ->
            val badge =
                when (hit.name) {
                    in builtIn -> stringResource(Res.string.jencore_regions_built_in)
                    in saved -> stringResource(Res.string.jencore_regions_saved_badge)
                    else -> null
                }
            HitRow(hit, badge)
        }
        if (result.unexplained > 0) {
            Text(
                text = stringResource(Res.string.jencore_regions_unexplained, result.unexplained),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (result.skipped > 0) {
            Text(
                text = stringResource(Res.string.jencore_regions_skipped, result.skipped),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HitRow(hit: MeshCoreRegionHit, badge: String?) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = hit.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            Text(
                text =
                listOfNotNull(stringResource(Res.string.jencore_regions_packets, hit.packets), badge)
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!hit.likely) {
            Text(
                text = stringResource(Res.string.jencore_regions_chance),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun TryNameField(enabled: Boolean, onTry: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.replace("\n", "") },
            label = { Text(stringResource(Res.string.jencore_regions_try_label)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = {
                onTry(name)
                name = ""
            },
            enabled = enabled && name.isNotBlank(),
        ) {
            Text(stringResource(Res.string.jencore_regions_try))
        }
    }
}

@Composable
private fun SavedRegions(saved: List<String>, onForget: (String) -> Unit) {
    if (saved.isEmpty()) return
    Column {
        Text(
            text = stringResource(Res.string.jencore_regions_saved_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        saved.forEach { name ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(text = name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { onForget(name) }) {
                    Icon(
                        imageVector = MeshtasticIcons.Close,
                        contentDescription = stringResource(Res.string.jencore_regions_forget, name),
                    )
                }
            }
        }
    }
}

private const val MAX_HEIGHT = 460
private const val KEY_PREVIEW = 4
