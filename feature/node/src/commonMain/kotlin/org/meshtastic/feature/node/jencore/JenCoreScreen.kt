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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import org.meshtastic.core.resources.nexus
import org.meshtastic.core.resources.wardrive
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.MyLocation
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.NexusTarget

@Composable
fun JenCoreScreen(
    viewModel: JenCoreViewModel,
    modifier: Modifier = Modifier,
    onOpenWardrive: (() -> Unit)? = null,
    nexusExchanges: List<NexusExchange> = emptyList(),
    nexusTab: @Composable () -> Unit = {},
) {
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
                actions = { WardriveAction(onOpenWardrive) },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            JenCoreTabs(selectedTab = selectedTab, onSelect = { selectedTab = it })
            when (selectedTab) {
                NEXUS_TAB -> nexusTab()

                0 ->
                    CommandsTab(
                        contacts = knownContacts,
                        exchanges = nexusExchanges.filter { it.target == NexusTarget.Local && it.isJenCore },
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

/** The Nexus tab comes last, after the JenCore tabs that were already there. */
private const val NEXUS_TAB = 4

/** Entry to the wardrive screens; [onOpen] is null until the hidden-features unlock, so nothing is drawn before it. */
@Composable
private fun JenCoreTabs(selectedTab: Int, onSelect: (Int) -> Unit) {
    val titles =
        listOf(
            Res.string.jencore_commands,
            Res.string.jencore_packets,
            Res.string.jencore_contacts,
            Res.string.jencore_files,
            Res.string.nexus,
        )
    PrimaryTabRow(selectedTabIndex = selectedTab) {
        titles.forEachIndexed { index, title ->
            Tab(selected = selectedTab == index, onClick = { onSelect(index) }, text = { Text(stringResource(title)) })
        }
    }
}

@Composable
private fun WardriveAction(onOpen: (() -> Unit)?) {
    if (onOpen == null) return
    IconButton(onClick = onOpen) {
        Icon(imageVector = MeshtasticIcons.MyLocation, contentDescription = stringResource(Res.string.wardrive))
    }
}
