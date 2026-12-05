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
package org.meshtastic.feature.node.wardrive

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.wardrive.WardriveSession
import org.meshtastic.core.repository.Location
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.channel_traffic_packets
import org.meshtastic.core.resources.delete
import org.meshtastic.core.resources.wardrive
import org.meshtastic.core.resources.wardrive_delete_confirm
import org.meshtastic.core.resources.wardrive_explainer
import org.meshtastic.core.resources.wardrive_gps_fix
import org.meshtastic.core.resources.wardrive_gps_permission
import org.meshtastic.core.resources.wardrive_gps_waiting
import org.meshtastic.core.resources.wardrive_import
import org.meshtastic.core.resources.wardrive_import_name
import org.meshtastic.core.resources.wardrive_import_note
import org.meshtastic.core.resources.wardrive_no_sessions
import org.meshtastic.core.resources.wardrive_recording
import org.meshtastic.core.resources.wardrive_start
import org.meshtastic.core.resources.wardrive_stop
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.Delete
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.util.rememberOpenFileLauncher
import org.meshtastic.core.ui.util.rememberPreciseLocationPermissionState

private const val MINUTES_PER_HOUR = 60
private const val MILLIS_PER_MINUTE = 60_000L

/** "1 h 05 min" or "12 min". */
internal fun formatSessionDuration(millis: Long): String {
    val minutes = (millis.coerceAtLeast(0) / MILLIS_PER_MINUTE).toInt()
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return if (hours > 0) "$hours h ${rest.toString().padStart(2, '0')} min" else "$rest min"
}

@Composable
fun WardriveScreen(
    viewModel: WardriveViewModel,
    onOpenSession: (Long) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val activeId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val lastFix by viewModel.lastFix.collectAsStateWithLifecycle()
    val walkTest by viewModel.walkTest.collectAsStateWithLifecycle()
    val nodes by viewModel.nodes.collectAsStateWithLifecycle()
    val imported by viewModel.imported.collectAsStateWithLifecycle()
    val permission = rememberPreciseLocationPermissionState()
    var pendingDelete by remember { mutableStateOf<WardriveSession?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = { WardriveTopBar(onNavigateUp) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "control") {
                RecorderCard(
                    recording = activeId != null,
                    lastFix = lastFix,
                    permissionGranted = permission.isGranted,
                    onStart = {
                        // Start either way: without permission the packets are still logged, flagged as having no fix.
                        if (!permission.isGranted) permission.request()
                        viewModel.start(DateFormatter.formatDateTime(nowMillis))
                    },
                    onStop = viewModel::stop,
                )
            }
            item(key = "walk") {
                WalkTestCard(walkTest, nodes, activeId != null, viewModel::startWalkTest, viewModel::stopWalkTest)
            }
            item(key = "import") { ImportCard(imported, viewModel::clearImportResult, viewModel::importGeoJson) }
            if (sessions.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(Res.string.wardrive_no_sessions),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            items(sessions, key = { it.id }) { session ->
                SessionRow(
                    session = session,
                    recording = session.id == activeId,
                    onClick = { onOpenSession(session.id) },
                    onDelete = { pendingDelete = session },
                )
            }
        }
    }

    pendingDelete?.let { session ->
        DeleteSessionDialog(
            session = session,
            onConfirm = {
                viewModel.delete(session.id)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun DeleteSessionDialog(session: WardriveSession, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(stringResource(Res.string.wardrive_delete_confirm, session.name, session.packetCount)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun RecorderCard(
    recording: Boolean,
    lastFix: Location?,
    permissionGranted: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = stringResource(Res.string.wardrive_explainer), style = MaterialTheme.typography.bodyMedium)
            if (recording) {
                Text(
                    text = stringResource(Res.string.wardrive_recording),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(text = gpsStatus(lastFix, permissionGranted), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.wardrive_stop))
                }
            } else {
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.wardrive_start))
                }
            }
        }
    }
}

@Composable
private fun gpsStatus(lastFix: Location?, permissionGranted: Boolean): String = when {
    !permissionGranted -> stringResource(Res.string.wardrive_gps_permission)

    lastFix == null -> stringResource(Res.string.wardrive_gps_waiting)

    else ->
        stringResource(
            Res.string.wardrive_gps_fix,
            lastFix.accuracyMeters?.let { NumberFormatter.format(it, 0) } ?: "?",
        )
}

@Composable
private fun SessionRow(session: WardriveSession, recording: Boolean, onClick: () -> Unit, onDelete: () -> Unit) {
    val end = session.endedAt ?: nowMillis
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = session.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text =
                    listOfNotNull(
                        stringResource(Res.string.wardrive_recording).takeIf { recording },
                        formatSessionDuration(end - session.startedAt),
                        stringResource(Res.string.channel_traffic_packets, session.packetCount),
                    )
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(imageVector = MeshtasticIcons.Delete, contentDescription = stringResource(Res.string.delete))
            }
        }
    }
}

@Composable
private fun WardriveTopBar(onNavigateUp: () -> Unit) {
    MainAppBar(
        title = stringResource(Res.string.wardrive),
        ourNode = null,
        showNodeChip = false,
        canNavigateUp = true,
        onNavigateUp = onNavigateUp,
        onClickChip = {},
        actions = {},
    )
}

/** The GeoJSON import button, what it does, and what the last import did (failures in red). */
@Composable
private fun ImportCard(imported: WardriveImportOutcome?, onClear: () -> Unit, onFile: (CommonUri, String) -> Unit) {
    val name = stringResource(Res.string.wardrive_import_name, DateFormatter.formatDateTime(nowMillis))
    val open = rememberOpenFileLauncher { uri -> if (uri != null) onFile(uri, name) }
    val onImport = {
        onClear()
        open("*/*")
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.wardrive_import))
        }
        Text(
            text = stringResource(Res.string.wardrive_import_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        imported?.let { outcome ->
            Text(
                text = importOutcomeText(outcome),
                style = MaterialTheme.typography.bodyMedium,
                color =
                if (outcome is WardriveImportOutcome.Stored) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
    }
}
