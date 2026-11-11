/*
 * Copyright (c) 2026 Meshtastic LLC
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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.jencore
import org.meshtastic.core.resources.jencore_commands
import org.meshtastic.core.resources.jencore_contacts
import org.meshtastic.core.resources.jencore_files
import org.meshtastic.core.resources.jencore_packets
import org.meshtastic.core.ui.component.MainAppBar

@Composable
fun JenCoreScreen(viewModel: JenCoreViewModel, modifier: Modifier = Modifier) {
    val knownContacts by viewModel.knownContacts.collectAsStateWithLifecycle()
    val packetLog by viewModel.packetLog.collectAsStateWithLifecycle()
    val rawContacts by viewModel.rawContacts.collectAsStateWithLifecycle()
    val fileManifest by viewModel.fileManifest.collectAsStateWithLifecycle()
    val downloadedFile by viewModel.downloadedFile.collectAsStateWithLifecycle()
    val vaultInfo by viewModel.vaultInfo.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.jencore),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = false,
                onNavigateUp = {},
                onClickChip = {},
                actions = {},
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(Res.string.jencore_commands)) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(Res.string.jencore_packets)) },
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(Res.string.jencore_contacts)) },
                )
                Tab(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    text = { Text(stringResource(Res.string.jencore_files)) },
                )
            }
            when (selectedTab) {
                0 ->
                    CommandsTab(
                        contacts = knownContacts,
                        onCommand = viewModel::send,
                        onTrace = viewModel::trace,
                        onPing = viewModel::ping,
                    )

                1 -> PacketLogTab(entries = packetLog)

                2 -> RawContactsTab(contacts = rawContacts)

                else ->
                    FilesTab(
                        manifest = fileManifest,
                        downloadedFile = downloadedFile,
                        vaultInfo = vaultInfo,
                        onDownload = viewModel::requestDownload,
                        onSaveFile = viewModel::saveDownloadedFile,
                        onUpload = viewModel::uploadFile,
                        onParseVault = viewModel::parseVault,
                    )
            }
        }
    }
}
