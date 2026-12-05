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
package org.meshtastic.feature.node.jencore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.model.NexusVaultInfo
import org.meshtastic.core.repository.XModemFile
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore_download
import org.meshtastic.core.resources.jencore_file_manifest
import org.meshtastic.core.resources.jencore_no_files
import org.meshtastic.core.resources.jencore_save_file
import org.meshtastic.core.resources.jencore_upload
import org.meshtastic.core.resources.jencore_upload_path
import org.meshtastic.core.resources.jencore_vault
import org.meshtastic.core.resources.jencore_vault_crc
import org.meshtastic.core.resources.jencore_vault_download
import org.meshtastic.core.resources.jencore_vault_open
import org.meshtastic.core.resources.jencore_vault_size
import org.meshtastic.core.resources.jencore_vault_version
import org.meshtastic.core.resources.jencore_vault_warning
import org.meshtastic.core.ui.util.rememberOpenFileLauncher
import org.meshtastic.core.ui.util.rememberSaveFileLauncher
import org.meshtastic.proto.FileInfo

@Suppress("LongMethod")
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
    var uploadPath by rememberSaveable { mutableStateOf("") }
    val saveLauncher = rememberSaveFileLauncher { uri -> onSaveFile(uri) }
    val uploadLauncher = rememberOpenFileLauncher { uri -> if (uri != null) onUpload(uploadPath, uri) }
    val vaultLauncher = rememberOpenFileLauncher { uri -> if (uri != null) onParseVault(uri) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(Res.string.jencore_file_manifest),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (manifest.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.jencore_no_files),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        manifest.forEach { file ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.file_name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = "${file.size_bytes} B",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onDownload(file.file_name) }) {
                                    Text(stringResource(Res.string.jencore_download))
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(Res.string.jencore_upload),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    OutlinedTextField(
                        value = uploadPath,
                        onValueChange = { uploadPath = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(Res.string.jencore_upload_path)) },
                        singleLine = true,
                    )
                    Button(
                        onClick = { uploadLauncher("*/*") },
                        enabled = uploadPath.isNotBlank(),
                    ) {
                        Text(stringResource(Res.string.jencore_upload))
                    }
                }
            }
        }
        if (downloadedFile != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(downloadedFile.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${downloadedFile.data.size} B",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                saveLauncher(downloadedFile.name.substringAfterLast('/'), "application/octet-stream")
                            },
                        ) {
                            Text(stringResource(Res.string.jencore_save_file))
                        }
                    }
                }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(Res.string.jencore_vault),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onDownload("/nexus.bin") }) {
                            Text(stringResource(Res.string.jencore_vault_download))
                        }
                        OutlinedButton(onClick = { vaultLauncher("application/octet-stream") }) {
                            Text(stringResource(Res.string.jencore_vault_open))
                        }
                    }
                    vaultInfo?.let { VaultSummary(it) }
                }
            }
        }
    }
}

private const val VAULT_LABEL_WEIGHT = 0.4f
private const val VAULT_VALUE_WEIGHT = 0.6f

@Composable
private fun VaultSummary(info: NexusVaultInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text =
            "${stringResource(Res.string.jencore_vault_version)} ${info.version} · " +
                "${stringResource(Res.string.jencore_vault_size)} ${info.sizeBytes} B · " +
                "${stringResource(Res.string.jencore_vault_crc)} ${if (info.crcValid) "OK" else "MISMATCH"}",
            style = MaterialTheme.typography.bodySmall,
            color = if (info.crcValid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        )
        info.warning?.let {
            Text(
                text = "${stringResource(Res.string.jencore_vault_warning)}: $it",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        info.fields
            .groupBy { it.group }
            .forEach { (group, fields) ->
                Text(group, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                fields.forEach { field ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = field.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(VAULT_LABEL_WEIGHT),
                        )
                        Text(
                            text = field.value,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(VAULT_VALUE_WEIGHT),
                        )
                    }
                }
            }
    }
}
