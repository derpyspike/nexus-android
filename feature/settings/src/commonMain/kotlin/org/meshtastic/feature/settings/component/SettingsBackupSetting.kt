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
package org.meshtastic.feature.settings.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.meshtastic.core.repository.SettingsRestoreResult
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.cancel
import org.meshtastic.core.resources.settings_backup
import org.meshtastic.core.resources.settings_backup_not_a_backup
import org.meshtastic.core.resources.settings_backup_note
import org.meshtastic.core.resources.settings_backup_private
import org.meshtastic.core.resources.settings_backup_read_failed
import org.meshtastic.core.resources.settings_backup_restore
import org.meshtastic.core.resources.settings_backup_restore_confirm
import org.meshtastic.core.resources.settings_backup_restored
import org.meshtastic.core.resources.settings_backup_save
import org.meshtastic.core.resources.settings_backup_save_failed
import org.meshtastic.core.resources.settings_backup_saved
import org.meshtastic.core.ui.util.rememberOpenFileLauncher
import org.meshtastic.core.ui.util.rememberSaveFileLauncher

private const val FILE_NAME = "jentastic-settings.json"
private const val MIME_TYPE = "application/json"

/**
 * Saves the app's own settings to a file and reads them back. The databases have their own backup; this is the other
 * half. Restoring replaces settings, so it asks first, in red.
 */
@Composable
fun SettingsBackupSetting(modifier: Modifier = Modifier, viewModel: SettingsBackupViewModel = koinViewModel()) {
    val outcome by viewModel.outcome.collectAsStateWithLifecycle()
    val save = rememberSaveFileLauncher { uri -> viewModel.backup(uri) }
    val open = rememberOpenFileLauncher { uri -> if (uri != null) viewModel.restore(uri) }
    var confirmRestore by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = stringResource(Res.string.settings_backup), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(Res.string.settings_backup_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(Res.string.settings_backup_private),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { save(FILE_NAME, MIME_TYPE) }) {
                Text(stringResource(Res.string.settings_backup_save))
            }
            OutlinedButton(onClick = { confirmRestore = true }) {
                Text(stringResource(Res.string.settings_backup_restore))
            }
        }
        outcome?.let { OutcomeText(it) }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text(stringResource(Res.string.settings_backup_restore)) },
            text = {
                Text(
                    text = stringResource(Res.string.settings_backup_restore_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRestore = false
                        open("*/*")
                    },
                ) {
                    Text(
                        text = stringResource(Res.string.settings_backup_restore),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}

@Composable
private fun OutcomeText(outcome: SettingsBackupOutcome) {
    val restored = (outcome as? SettingsBackupOutcome.Restored)?.result
    val text =
        when {
            outcome == SettingsBackupOutcome.Saved -> stringResource(Res.string.settings_backup_saved)

            outcome == SettingsBackupOutcome.SaveFailed -> stringResource(Res.string.settings_backup_save_failed)

            outcome == SettingsBackupOutcome.ReadFailed -> stringResource(Res.string.settings_backup_read_failed)

            restored is SettingsRestoreResult.Restored ->
                stringResource(Res.string.settings_backup_restored, restored.values, restored.stores, restored.skipped)

            else -> stringResource(Res.string.settings_backup_not_a_backup)
        }
    val good = outcome == SettingsBackupOutcome.Saved || restored is SettingsRestoreResult.Restored
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
    )
}
