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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.NexusVaultInfo
import org.meshtastic.core.model.NexusVaultParser
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.meshCoreChannelsOf
import org.meshtastic.core.model.meshCoreRegionsWith
import org.meshtastic.core.repository.FileService
import org.meshtastic.core.repository.JenCoreRawRepository
import org.meshtastic.core.repository.MeshLogRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.core.repository.XModemFile
import org.meshtastic.core.repository.XModemManager
import org.meshtastic.core.repository.XModemUploadResult
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.UiText
import org.meshtastic.core.resources.jencore_download_complete
import org.meshtastic.core.resources.jencore_download_started
import org.meshtastic.core.resources.jencore_file_save_failed
import org.meshtastic.core.resources.jencore_file_saved
import org.meshtastic.core.resources.jencore_upload_failed
import org.meshtastic.core.resources.jencore_upload_success
import org.meshtastic.core.resources.jencore_vault_parse_failed
import org.meshtastic.core.resources.nexus_channel_missing
import org.meshtastic.core.resources.nexus_command_refused
import org.meshtastic.core.resources.nexus_command_sent
import org.meshtastic.core.ui.util.SnackbarManager
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.domain.usecase.NexusCommandSendResult
import org.meshtastic.feature.node.domain.usecase.SendNexusCommandUseCase
import org.meshtastic.feature.node.model.JenCoreCommand
import org.meshtastic.feature.node.model.NEXUS_SAVE_COMMAND
import org.meshtastic.feature.node.model.RAW_MODE_CHECK_COMMAND
import org.meshtastic.feature.node.model.RAW_MODE_ON_COMMAND
import org.meshtastic.feature.node.model.jenCorePingCommand
import org.meshtastic.feature.node.model.jenCorePingTargetOrNull

@Suppress("LongParameterList")
@KoinViewModel
class JenCoreViewModel(
    private val sendNexusCommandUseCase: SendNexusCommandUseCase,
    nodeRepository: NodeRepository,
    private val rawRepository: JenCoreRawRepository,
    meshLogRepository: MeshLogRepository,
    radioConfigRepository: RadioConfigRepository,
    private val xModemManager: XModemManager,
    private val fileService: FileService,
    private val snackbarManager: SnackbarManager,
    uiPrefs: UiPrefs,
    private val resolveUiText: suspend (UiText) -> String = { it.resolve() },
) : ViewModel() {

    /** Latest ADVERT per MeshCore public key from the raw tunnel. */
    val rawContacts: StateFlow<List<RawTunnelContact>> =
        rawRepository.observeContacts().stateInWhileSubscribed(initialValue = emptyList())

    /** Everyone a trace or ping can be aimed at: the raw-tunnel contacts first, then keyed JenCore nodes. */
    val traceContacts: StateFlow<List<TraceContact>> =
        combine(rawRepository.observeContacts(), nodeRepository.getNodes()) { raw, nodes ->
            traceContacts(raw, nodes)
        }
            .stateInWhileSubscribed(initialValue = emptyList())

    /** Converted JenCore packets and raw tunnel frames in one newest-first list, decoded as far as the app can. */
    val packetRows: StateFlow<List<JenCorePacketRow>> =
        combine(
            meshLogRepository.getJenCoreLogs(),
            rawRepository.observePackets(),
            radioConfigRepository.channelSetFlow.map(::meshCoreChannelsOf),
            uiPrefs.meshCoreRegions.map(::meshCoreRegionsWith),
        ) { converted, raw, channels, regions ->
            (converted.map { it.toPacketRow() } + raw.map { it.toPacketRow(channels, regions) })
                .sortedByDescending {
                    it.time
                }
        }
            .stateInWhileSubscribed(initialValue = emptyList())

    /** When the newest raw tunnel frame arrived, or null when none is stored. */
    val lastRawFrameTime: StateFlow<Long?> =
        rawRepository
            .observePackets()
            .map { packets -> packets.maxOfOrNull { it.receivedDate } }
            .stateInWhileSubscribed(initialValue = null)

    /** The clock, ticking once a minute, so the "no raw frames lately" notice appears without new packets. */
    val now: StateFlow<Long> = flow {
        while (true) {
            emit(nowMillis)
            delay(CLOCK_TICK_MILLIS)
        }
    }
        .stateInWhileSubscribed(initialValue = nowMillis)

    private val _rawCheckRequestedAt = MutableStateFlow<Long?>(null)

    /** When the user last asked to check RAW mode, until the answer has been handled; null otherwise. */
    val rawCheckRequestedAt: StateFlow<Long?> = _rawCheckRequestedAt.asStateFlow()

    val fileManifest = radioConfigRepository.fileManifestFlow.stateInWhileSubscribed(initialValue = emptyList())

    private val _downloadedFile = MutableStateFlow<XModemFile?>(null)
    val downloadedFile: StateFlow<XModemFile?> = _downloadedFile.asStateFlow()

    private val _vaultInfo = MutableStateFlow<NexusVaultInfo?>(null)
    val vaultInfo: StateFlow<NexusVaultInfo?> = _vaultInfo.asStateFlow()

    init {
        viewModelScope.launch {
            xModemManager.fileTransferFlow.collect { file ->
                _downloadedFile.value = file
                if (file.name.substringAfterLast('/').equals(VAULT_FILE_NAME, ignoreCase = true)) {
                    _vaultInfo.value = NexusVaultParser.parse(file.data)
                }
                snackbarManager.showSnackbar(resolveUiText(UiText.Resource(Res.string.jencore_download_complete)))
            }
        }
    }

    fun clearRawPackets() = viewModelScope.launch { rawRepository.deleteAll() }

    fun requestDownload(path: String) {
        // The manifest size lets the transfer drop XModem padding exactly instead of guessing from trailing 0x1A.
        val expectedSize = fileManifest.value.firstOrNull { it.file_name == path }?.size_bytes
        xModemManager.requestFile(path, expectedSize)
        viewModelScope.launch {
            snackbarManager.showSnackbar(resolveUiText(UiText.Resource(Res.string.jencore_download_started)))
        }
    }

    fun saveDownloadedFile(uri: CommonUri) = viewModelScope.launch {
        val file = _downloadedFile.value ?: return@launch
        val ok = fileService.write(uri) { sink -> sink.write(file.data) }
        snackbarManager.showSnackbar(
            resolveUiText(
                UiText.Resource(if (ok) Res.string.jencore_file_saved else Res.string.jencore_file_save_failed),
            ),
        )
    }

    fun uploadFile(path: String, uri: CommonUri) = viewModelScope.launch {
        var bytes: ByteArray? = null
        val read = fileService.read(uri) { source -> bytes = source.readByteArray() }
        if (!read || bytes == null) {
            snackbarManager.showSnackbar(resolveUiText(UiText.Resource(Res.string.jencore_upload_failed)))
            return@launch
        }
        val result = xModemManager.uploadFile(path, bytes)
        val text =
            if (result == XModemUploadResult.SUCCESS) {
                Res.string.jencore_upload_success
            } else {
                Res.string.jencore_upload_failed
            }
        snackbarManager.showSnackbar(resolveUiText(UiText.Resource(text)))
    }

    fun parseVault(uri: CommonUri) = viewModelScope.launch {
        var bytes: ByteArray? = null
        val read = fileService.read(uri) { source -> bytes = source.readByteArray() }
        val parsed = bytes?.let(NexusVaultParser::parse)
        _vaultInfo.value = parsed
        if (!read || parsed == null) {
            snackbarManager.showSnackbar(resolveUiText(UiText.Resource(Res.string.jencore_vault_parse_failed)))
        }
    }

    fun send(command: JenCoreCommand) {
        viewModelScope.launch { sendAndReport(command.format()) }
    }

    /** Asks the connected radio for its feature mask; the answer decides whether to offer turning RAW on. */
    fun checkRawMode() {
        _rawCheckRequestedAt.value = nowMillis
        viewModelScope.launch { sendAndReport(RAW_MODE_CHECK_COMMAND) }
    }

    /**
     * Ends the RAW check. With [enable] (only after the user confirmed) it turns RAW on, then saves when [save] so it
     * survives a reboot.
     */
    fun finishRawCheck(enable: Boolean = false, save: Boolean = false) {
        _rawCheckRequestedAt.value = null
        if (!enable) return
        viewModelScope.launch {
            sendAndReport(RAW_MODE_ON_COMMAND)
            if (save) {
                // A gap so the radio has answered the first command before the second arrives.
                delay(SAVE_GAP_MILLIS)
                sendAndReport(NEXUS_SAVE_COMMAND)
            }
        }
    }

    // The button is disabled for invalid input, so a null here means a caller skipped the UI check: send nothing.
    fun ping(target: String, hashSize: Int) {
        val wireTarget = jenCorePingTargetOrNull(target) ?: return
        viewModelScope.launch { sendAndReport(jenCorePingCommand(wireTarget, hashSize)) }
    }

    private suspend fun sendAndReport(command: String) {
        val text =
            when (sendNexusCommandUseCase(command)) {
                NexusCommandSendResult.SENT -> Res.string.nexus_command_sent
                NexusCommandSendResult.REFUSED -> Res.string.nexus_command_refused
                NexusCommandSendResult.CHANNEL_MISSING -> Res.string.nexus_channel_missing
            }
        snackbarManager.showSnackbar(resolveUiText(UiText.Resource(text)))
    }

    private companion object {
        const val VAULT_FILE_NAME = "nexus.bin"
        const val CLOCK_TICK_MILLIS = 60_000L
        const val SAVE_GAP_MILLIS = 2_000L
    }
}
