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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed

/** The stored Nexus channel choice and the connected radio's channel names to choose from. */
@KoinViewModel
class NexusChannelViewModel(private val uiPrefs: UiPrefs, radioConfigRepository: RadioConfigRepository) : ViewModel() {
    /** The chosen channel name; empty means the automatic choice. */
    val chosen: StateFlow<String> = uiPrefs.nexusChannelName

    val channelNames: StateFlow<List<String>> =
        radioConfigRepository.channelSetFlow
            .map { set -> set.settings.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct() }
            .stateInWhileSubscribed(initialValue = emptyList())

    fun choose(name: String) = uiPrefs.setNexusChannelName(name)
}
