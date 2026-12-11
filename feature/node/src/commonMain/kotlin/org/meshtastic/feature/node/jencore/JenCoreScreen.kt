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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.companion
import org.meshtastic.core.resources.jencore
import org.meshtastic.core.resources.jencore_files
import org.meshtastic.core.resources.jencore_packets
import org.meshtastic.core.resources.nexus
import org.meshtastic.core.resources.wardrive
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.MyLocation
import org.meshtastic.feature.node.jencore.admin.RepeaterAdminDialog
import org.meshtastic.feature.node.jencore.companion.CompanionTab
import org.meshtastic.feature.node.jencore.discover.DiscoverRow
import org.meshtastic.feature.node.jencore.discover.JenCoreDiscoverViewModel
import org.meshtastic.feature.node.jencore.discover.RegionScanDialog
import org.meshtastic.feature.node.jencore.discover.RepeaterDiscoveryDialog
import org.meshtastic.feature.node.jencore.trace.JenCoreTraceViewModel
import org.meshtastic.feature.node.jencore.trace.TraceDialog
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.RawMode
import org.meshtastic.feature.node.model.RawModeReading
import org.meshtastic.feature.node.model.latestLocalRawMode
import org.meshtastic.feature.node.model.rawFramesQuiet

// The view models go to small page composables that only read them, which keeps this one under the length limit.
@Suppress("ViewModelForwarding")
@Composable
fun JenCoreScreen(
    viewModel: JenCoreViewModel,
    modifier: Modifier = Modifier,
    onOpenWardrive: (() -> Unit)? = null,
    nexusExchanges: List<NexusExchange> = emptyList(),
    nexusTab: @Composable () -> Unit = {},
) {
    val traceContacts by viewModel.traceContacts.collectAsStateWithLifecycle()
    val packetRows by viewModel.packetRows.collectAsStateWithLifecycle()
    val rawContacts by viewModel.rawContacts.collectAsStateWithLifecycle()
    val lastRawFrameTime by viewModel.lastRawFrameTime.collectAsStateWithLifecycle()
    val now by viewModel.now.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var adminKey by rememberSaveable { mutableStateOf<String?>(null) }
    AdminPage(adminKey = adminKey, contacts = rawContacts, onClose = { adminKey = null })
    val tracer: JenCoreTraceViewModel = koinViewModel()
    TracePage(tracer = tracer, contacts = rawContacts)
    val rawMode = remember(nexusExchanges) { latestLocalRawMode(nexusExchanges) }
    RawCheckPage(viewModel = viewModel, rawMode = rawMode)

    Scaffold(
        modifier = modifier,
        topBar = { JenCoreTopBar(onOpenWardrive) },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            JenCoreTabs(selectedTab = selectedTab, onSelect = { selectedTab = it })
            if (selectedTab in CONTACTS_TAB..PACKETS_TAB && rawFramesQuiet(lastRawFrameTime, now)) {
                RawQuietNotice(lastRawFrameTime = lastRawFrameTime, onCheck = viewModel::checkRawMode)
            }
            when (selectedTab) {
                NEXUS_TAB -> nexusTab()

                PACKETS_TAB ->
                    PacketLogTab(
                        rows = packetRows,
                        contacts = rawContacts,
                        now = now,
                        onClear = viewModel::clearRawPackets,
                    )

                CONTACTS_TAB ->
                    CompanionTab(
                        viewModel = koinViewModel(),
                        onManage = { adminKey = it },
                        onTrace = { key ->
                            rawContacts.firstOrNull { it.publicKey.hex() == key }?.let(tracer::traceContact)
                        },
                    ) { onMessage ->
                        ContactsPage(
                            contacts = rawContacts,
                            traceContacts = traceContacts,
                            tracer = tracer,
                            onManage = { adminKey = it.publicKey.hex() },
                            onMessage = onMessage,
                        )
                    }

                else -> FilesPage(viewModel)
            }
        }
    }
}

/** Answers a RAW mode check the user started, once the radio replied. */
@Composable
private fun RawCheckPage(viewModel: JenCoreViewModel, rawMode: RawModeReading?) {
    val rawCheckRequestedAt by viewModel.rawCheckRequestedAt.collectAsStateWithLifecycle()
    RawCheckAnswer(
        rawCheckRequestedAt = rawCheckRequestedAt,
        rawMode = rawMode,
        onFinish = viewModel::finishRawCheck,
    )
}

@Composable
private fun FilesPage(viewModel: JenCoreViewModel) {
    val fileManifest by viewModel.fileManifest.collectAsStateWithLifecycle()
    val downloadedFile by viewModel.downloadedFile.collectAsStateWithLifecycle()
    val vaultInfo by viewModel.vaultInfo.collectAsStateWithLifecycle()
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

/** Offers to turn RAW on when the answer to "Check RAW mode" says it is off; any other answer just ends the check. */
@Composable
private fun RawCheckAnswer(
    rawCheckRequestedAt: Long?,
    rawMode: RawModeReading?,
    onFinish: (enable: Boolean, save: Boolean) -> Unit,
) {
    val finish by rememberUpdatedState(onFinish)
    // Only an answer that arrived after the button was pressed counts; an old "off" must not open the dialog.
    val answer = rawCheckRequestedAt?.let { asked -> rawMode?.takeIf { it.time >= asked } } ?: return
    if (answer.mode == RawMode.OFF) {
        RawModeEnableDialog(onConfirm = { save -> finish(true, save) }, onDismiss = { finish(false, false) })
    } else {
        // "On" needs no dialog: the card already shows it, so the check simply ends.
        SideEffect { finish(false, false) }
    }
}

@Composable
private fun JenCoreTopBar(onOpenWardrive: (() -> Unit)?) {
    MainAppBar(
        title = stringResource(Res.string.jencore),
        ourNode = null,
        showNodeChip = false,
        canNavigateUp = false,
        onNavigateUp = {},
        onClickChip = {},
        actions = { WardriveAction(onOpenWardrive) },
    )
}

/** The admin page for [adminKey], following the newest copy of that contact as adverts refresh the list. */
@Composable
private fun AdminPage(adminKey: String?, contacts: List<RawTunnelContact>, onClose: () -> Unit) {
    val contact = adminKey?.let { key -> contacts.firstOrNull { it.publicKey.hex() == key } } ?: return
    val names = remember(contacts) { MeshCoreHashNames.from(contacts) }
    RepeaterAdminDialog(contact = contact, onDismiss = onClose, names = names)
}

/** The contact list with the two discovery buttons above it and their dialogs. */
@Composable
private fun ContactsPage(
    contacts: List<RawTunnelContact>,
    traceContacts: List<TraceContact>,
    tracer: JenCoreTraceViewModel,
    onManage: (RawTunnelContact) -> Unit,
    onMessage: (RawTunnelContact) -> Unit,
    discoverer: JenCoreDiscoverViewModel = koinViewModel(),
) {
    val repeaters by discoverer.repeaters.collectAsStateWithLifecycle()
    val regions by discoverer.regions.collectAsStateWithLifecycle()
    val saved by discoverer.savedRegions.collectAsStateWithLifecycle()
    repeaters?.let { discovery ->
        RepeaterDiscoveryDialog(
            discovery = discovery,
            contacts = contacts,
            onAgain = discoverer::discoverRepeaters,
            onTrace = { title, key ->
                discoverer.closeRepeaters()
                tracer.traceNeighbour(title, key)
            },
            onDismiss = discoverer::closeRepeaters,
        )
    }
    regions?.let { scan ->
        RegionScanDialog(
            state = scan,
            saved = saved,
            onTry = discoverer::scanRegions,
            onSave = discoverer::saveRegions,
            onForget = discoverer::forgetRegion,
            onDismiss = discoverer::closeRegions,
        )
    }
    var tracePath by rememberSaveable { mutableStateOf(false) }
    if (tracePath) {
        ManualTraceDialog(
            contacts = traceContacts,
            onTrace = { hashSize, path ->
                tracePath = false
                tracer.traceManual(hashSize, path)
            },
            onDismiss = { tracePath = false },
        )
    }
    Column(modifier = Modifier.fillMaxSize()) {
        DiscoverRow(
            onRepeaters = discoverer::discoverRepeaters,
            onRegions = { discoverer.scanRegions() },
            onTracePath = { tracePath = true },
        )
        RawContactsTab(contacts = contacts, onManage = onManage, onTrace = tracer::traceContact, onMessage = onMessage)
    }
}

/** The open in-app trace, if any, with hop names from the raw-tunnel contacts. */
@Composable
private fun TracePage(tracer: JenCoreTraceViewModel, contacts: List<RawTunnelContact>) {
    val run by tracer.run.collectAsStateWithLifecycle()
    val current = run ?: return
    val names = remember(contacts) { MeshCoreHashNames.from(contacts) }
    TraceDialog(run = current, names = names, onRetry = tracer::retry, onDismiss = tracer::close)
}

/** The companion comes first: it is what the screen is opened for most. The Nexus tab is last. */
private const val CONTACTS_TAB = 0
private const val PACKETS_TAB = 1
private const val NEXUS_TAB = 3

/** Entry to the wardrive screens; [onOpen] is null until the hidden-features unlock, so nothing is drawn before it. */
@Composable
private fun JenCoreTabs(selectedTab: Int, onSelect: (Int) -> Unit) {
    val titles =
        listOf(
            Res.string.companion,
            Res.string.jencore_packets,
            Res.string.jencore_files,
            Res.string.nexus,
        )
    PrimaryTabRow(selectedTabIndex = selectedTab) {
        titles.forEachIndexed { index, title ->
            Tab(
                selected = selectedTab == index,
                onClick = { onSelect(index) },
                text = { Text(stringResource(title), maxLines = 1) },
            )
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
