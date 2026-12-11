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

package org.meshtastic.feature.node.jencore

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.model.NexusVaultField
import org.meshtastic.core.model.NexusVaultInfo
import org.meshtastic.core.repository.XModemFile
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_download
import org.meshtastic.core.resources.jencore_downloaded
import org.meshtastic.core.resources.jencore_file_manifest
import org.meshtastic.core.resources.jencore_no_files
import org.meshtastic.core.resources.jencore_save_file
import org.meshtastic.core.resources.jencore_upload
import org.meshtastic.core.resources.jencore_upload_path
import org.meshtastic.core.resources.jencore_vault
import org.meshtastic.core.resources.jencore_vault_about
import org.meshtastic.core.resources.jencore_vault_crc_bad
import org.meshtastic.core.resources.jencore_vault_crc_ok
import org.meshtastic.core.resources.jencore_vault_download
import org.meshtastic.core.resources.jencore_vault_fields
import org.meshtastic.core.resources.jencore_vault_no_match
import org.meshtastic.core.resources.jencore_vault_open
import org.meshtastic.core.resources.jencore_vault_search
import org.meshtastic.core.resources.jencore_vault_size
import org.meshtastic.core.resources.jencore_vault_version
import org.meshtastic.core.resources.jencore_vault_warning
import org.meshtastic.core.ui.icon.Download
import org.meshtastic.core.ui.icon.ExpandLess
import org.meshtastic.core.ui.icon.ExpandMore
import org.meshtastic.core.ui.icon.Folder
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Search
import org.meshtastic.core.ui.icon.Upload
import org.meshtastic.core.ui.util.rememberOpenFileLauncher
import org.meshtastic.core.ui.util.rememberSaveFileLauncher
import org.meshtastic.feature.node.nexus.NexusConfigCard
import org.meshtastic.feature.node.nexus.NexusNote
import org.meshtastic.feature.node.nexus.NexusPill
import org.meshtastic.feature.node.nexus.StatTile
import org.meshtastic.proto.FileInfo

/** A size the way a file list shows it: bytes below one kilobyte, then kilobytes with one decimal. */
internal fun formatFileSize(bytes: Long): String = if (bytes < BYTES_PER_KB) {
    "$bytes B"
} else {
    val tenths = bytes * TENTHS / BYTES_PER_KB
    "${tenths / TENTHS}.${tenths % TENTHS} kB"
}

/** The vault's fields that match [query] in their group, label or value, by group in the order the vault has them. */
internal fun vaultGroups(fields: List<NexusVaultField>, query: String): List<Pair<String, List<NexusVaultField>>> {
    val text = query.trim()
    return fields
        .filter { field ->
            text.isEmpty() ||
                field.group.contains(text, ignoreCase = true) ||
                field.label.contains(text, ignoreCase = true) ||
                field.value.contains(text, ignoreCase = true)
        }
        .groupBy { it.group }
        .toList()
}

/**
 * The radio's files and the Nexus vault: what the radio lists with a download each, a file just downloaded with the way
 * to save it, an upload, and the vault (`/nexus.bin`) decoded into its groups.
 */
@Composable
internal fun FilesTab(
    manifest: List<FileInfo>,
    downloadedFile: XModemFile?,
    vaultInfo: NexusVaultInfo?,
    onDownload: (String) -> Unit,
    onSaveFile: (CommonUri) -> Unit,
    onUpload: (String, CommonUri) -> Unit,
    onParseVault: (CommonUri) -> Unit,
) {
    val saveLauncher = rememberSaveFileLauncher { uri -> onSaveFile(uri) }
    val vaultLauncher = rememberOpenFileLauncher { uri -> if (uri != null) onParseVault(uri) }
    var query by rememberSaveable { mutableStateOf("") }
    // Groups start closed: a vault has well over a hundred fields, and the summary is what is looked at first.
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (downloadedFile != null) {
            item(key = "downloaded") {
                DownloadedCard(downloadedFile) {
                    saveLauncher(downloadedFile.name.substringAfterLast('/'), "application/octet-stream")
                }
            }
        }
        item(key = "files") { ManifestCard(manifest, onDownload) }
        item(key = "upload") { UploadCard(onUpload) }
        item(key = "vault") {
            VaultCard(
                info = vaultInfo,
                query = query,
                onQuery = { query = it },
                onDownload = { onDownload(VAULT_PATH) },
                onOpen = { vaultLauncher("application/octet-stream") },
            )
        }
        vaultInfo?.let { info ->
            vaultGroupItems(
                groups = vaultGroups(info.fields, query),
                searching = query.isNotBlank(),
                open = open,
                onToggle = { group -> open = if (group in open) open - group else open + group },
            )
        }
    }
}

/** A file that just arrived from the radio. It comes first: saving it is the next thing to do. */
@Composable
private fun DownloadedCard(file: XModemFile, onSave: () -> Unit) {
    NexusConfigCard(
        title = stringResource(Res.string.jencore_downloaded),
        trailing = {
            NexusPill(
                formatFileSize(file.data.size.toLong()),
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
            )
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = file.name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
            )
            Button(onClick = onSave) { Text(stringResource(Res.string.jencore_save_file)) }
        }
    }
}

@Composable
private fun ManifestCard(manifest: List<FileInfo>, onDownload: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    NexusConfigCard(
        title = stringResource(Res.string.jencore_file_manifest),
        trailing = {
            if (manifest.isNotEmpty()) {
                NexusPill(manifest.size.toString(), scheme.surfaceVariant, scheme.onSurfaceVariant)
            }
        },
    ) {
        if (manifest.isEmpty()) NexusNote(stringResource(Res.string.jencore_no_files))
        Column {
            manifest.forEachIndexed { index, file ->
                if (index > 0) HorizontalDivider(color = scheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(MeshtasticIcons.Folder, contentDescription = null, tint = scheme.onSurfaceVariant)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = file.file_name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                        )
                        NexusNote(formatFileSize(file.size_bytes.toLong()))
                    }
                    IconButton(onClick = { onDownload(file.file_name) }) {
                        Icon(
                            MeshtasticIcons.Download,
                            contentDescription = stringResource(Res.string.jencore_download),
                            tint = scheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadCard(onUpload: (String, CommonUri) -> Unit) {
    var path by rememberSaveable { mutableStateOf("") }
    val launcher = rememberOpenFileLauncher { uri -> if (uri != null) onUpload(path, uri) }
    NexusConfigCard(title = stringResource(Res.string.jencore_upload)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = path,
                onValueChange = { path = it },
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(Res.string.jencore_upload_path)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            )
            FilledTonalButton(onClick = { launcher("*/*") }, enabled = path.isNotBlank()) {
                Icon(MeshtasticIcons.Upload, contentDescription = stringResource(Res.string.jencore_upload))
            }
        }
    }
}

/** The vault's own card: where to get one, and once one is decoded its version, size and checksum at a glance. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VaultCard(
    info: NexusVaultInfo?,
    query: String,
    onQuery: (String) -> Unit,
    onDownload: () -> Unit,
    onOpen: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    NexusConfigCard(
        title = stringResource(Res.string.jencore_vault),
        trailing = {
            if (info != null) {
                NexusPill(
                    stringResource(
                        if (info.crcValid) Res.string.jencore_vault_crc_ok else Res.string.jencore_vault_crc_bad,
                    ),
                    if (info.crcValid) scheme.primary else scheme.error,
                    if (info.crcValid) scheme.onPrimary else scheme.onError,
                )
            }
        },
    ) {
        if (info == null) NexusNote(stringResource(Res.string.jencore_vault_about))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onDownload) {
                Icon(MeshtasticIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(Res.string.jencore_vault_download), modifier = Modifier.padding(start = 6.dp))
            }
            OutlinedButton(onClick = onOpen) { Text(stringResource(Res.string.jencore_vault_open)) }
        }
        if (info != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(stringResource(Res.string.jencore_vault_version), info.version.toString(), Modifier.weight(1f))
                StatTile(
                    stringResource(Res.string.jencore_vault_size),
                    formatFileSize(info.sizeBytes.toLong()),
                    Modifier.weight(1f),
                )
                StatTile(
                    stringResource(Res.string.jencore_vault_fields),
                    info.fields.size.toString(),
                    Modifier.weight(1f),
                )
            }
            info.warning?.let {
                NexusNote("${stringResource(Res.string.jencore_vault_warning)}: $it", error = true)
            }
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                leadingIcon = { Icon(MeshtasticIcons.Search, contentDescription = null) },
                placeholder = { Text(stringResource(Res.string.jencore_vault_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** One card per vault group, closed until tapped; while searching every group that has a match is open. */
private fun LazyListScope.vaultGroupItems(
    groups: List<Pair<String, List<NexusVaultField>>>,
    searching: Boolean,
    open: List<String>,
    onToggle: (String) -> Unit,
) {
    if (groups.isEmpty()) {
        item(key = "vault-none") { NexusNote(stringResource(Res.string.jencore_vault_no_match)) }
    }
    items(groups, key = { "vault-${it.first}" }) { (group, fields) ->
        VaultGroupCard(
            group = group,
            fields = fields,
            expanded = searching || group in open,
            onToggle = { onToggle(group) },
        )
    }
}

@Composable
private fun VaultGroupCard(group: String, fields: List<NexusVaultField>, expanded: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    NexusConfigCard(
        title = group,
        modifier = Modifier.clickable(onClick = onToggle),
        trailing = {
            NexusPill(fields.size.toString(), scheme.surfaceVariant, scheme.onSurfaceVariant)
            Icon(
                if (expanded) MeshtasticIcons.ExpandLess else MeshtasticIcons.ExpandMore,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
            )
        },
    ) {
        AnimatedVisibility(visible = expanded) {
            SelectionContainer {
                Column {
                    fields.forEachIndexed { index, field ->
                        if (index > 0) HorizontalDivider(color = scheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = field.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.weight(VAULT_LABEL_WEIGHT),
                            )
                            Text(
                                text = field.value,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(VAULT_VALUE_WEIGHT),
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val VAULT_PATH = "/nexus.bin"
private const val VAULT_LABEL_WEIGHT = 0.45f
private const val VAULT_VALUE_WEIGHT = 0.55f
private const val BYTES_PER_KB = 1024L
private const val TENTHS = 10L
