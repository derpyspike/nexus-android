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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.repository.FileService
import org.meshtastic.core.repository.SettingsBackup
import org.meshtastic.core.repository.SettingsRestoreResult

/** What the last settings backup or restore did. */
sealed interface SettingsBackupOutcome {
    data object Saved : SettingsBackupOutcome

    data object SaveFailed : SettingsBackupOutcome

    data object ReadFailed : SettingsBackupOutcome

    data class Restored(val result: SettingsRestoreResult) : SettingsBackupOutcome
}

@KoinViewModel
class SettingsBackupViewModel(private val settingsBackup: SettingsBackup, private val fileService: FileService) :
    ViewModel() {
    private val _outcome = MutableStateFlow<SettingsBackupOutcome?>(null)
    val outcome: StateFlow<SettingsBackupOutcome?> = _outcome.asStateFlow()

    fun backup(uri: CommonUri) = viewModelScope.launch {
        val text = settingsBackup.export()
        val saved = fileService.write(uri) { sink -> sink.writeUtf8(text) }
        _outcome.value = if (saved) SettingsBackupOutcome.Saved else SettingsBackupOutcome.SaveFailed
    }

    fun restore(uri: CommonUri) = viewModelScope.launch {
        var text: String? = null
        val read = fileService.read(uri) { source -> text = source.readUtf8() }
        val content = text?.takeIf { read }
        _outcome.value =
            if (content == null) {
                SettingsBackupOutcome.ReadFailed
            } else {
                SettingsBackupOutcome.Restored(settingsBackup.restore(content))
            }
    }
}
