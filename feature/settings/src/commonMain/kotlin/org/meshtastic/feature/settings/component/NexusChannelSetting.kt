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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_channel_auto
import org.meshtastic.core.resources.nexus_channel_not_on_radio
import org.meshtastic.core.resources.nexus_channel_setting
import org.meshtastic.core.resources.nexus_channel_setting_summary
import org.meshtastic.core.ui.component.DropDownPreference

/**
 * Chooses the channel Nexus commands use. The choice is kept by name, so it follows the channel between radios; a
 * chosen name the connected radio does not have stays selected and is marked, rather than silently replaced.
 */
@Composable
fun NexusChannelSetting(viewModel: NexusChannelViewModel = koinViewModel()) {
    val chosen by viewModel.chosen.collectAsStateWithLifecycle()
    val names by viewModel.channelNames.collectAsStateWithLifecycle()
    val missing = chosen.isNotEmpty() && names.none { it.equals(chosen, ignoreCase = true) }
    val items =
        listOf("" to stringResource(Res.string.nexus_channel_auto)) +
            names.map { it to it } +
            listOfNotNull((chosen to stringResource(Res.string.nexus_channel_not_on_radio, chosen)).takeIf { missing })
    DropDownPreference(
        title = stringResource(Res.string.nexus_channel_setting),
        enabled = true,
        items = items,
        selectedItem = names.firstOrNull { it.equals(chosen, ignoreCase = true) } ?: chosen,
        onItemSelected = viewModel::choose,
        summary = stringResource(Res.string.nexus_channel_setting_summary),
    )
}
