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
package org.meshtastic.feature.node.wardrive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okio.BufferedSink
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.CommonUri
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.effectiveLongName
import org.meshtastic.core.model.wardrive.WardriveExport
import org.meshtastic.core.model.wardrive.WardriveImport
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.model.wardrive.WardriveSession
import org.meshtastic.core.model.wardrive.WardriveSource
import org.meshtastic.core.repository.FileService
import org.meshtastic.core.repository.JenCoreRawRepository
import org.meshtastic.core.repository.Location
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.WardriveRepository
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed

/** Sessions list with start and stop. */
@KoinViewModel
class WardriveViewModel(
    private val repository: WardriveRepository,
    private val walkTestRunner: WalkTestRunner,
    private val fileService: FileService,
    nodeRepository: NodeRepository,
) : ViewModel() {
    /** The walk test, if one runs. */
    val walkTest: StateFlow<WalkTestState> = walkTestRunner.state

    /** Nodes a walk test can trace, most recently heard first. */
    val nodes: StateFlow<List<Node>> =
        nodeRepository
            .getNodes()
            .map { all -> all.filter { it.num != nodeRepository.ourNodeInfo.value?.num }.take(MAX_WALK_TEST_NODES) }
            .stateInWhileSubscribed(initialValue = emptyList())

    private val _imported = MutableStateFlow<WardriveImportOutcome?>(null)

    /** What the last GeoJSON import did; null when there is nothing to report. */
    val imported: StateFlow<WardriveImportOutcome?> = _imported.asStateFlow()

    fun startWalkTest(node: Node, intervalSeconds: Int) =
        walkTestRunner.start(node.num, node.effectiveLongName, intervalSeconds)

    fun stopWalkTest() = walkTestRunner.stop()

    fun clearImportResult() {
        _imported.value = null
    }

    /** Reads a GeoJSON file this app exported and stores its packets as a new, finished session called [name]. */
    fun importGeoJson(uri: CommonUri, name: String) = viewModelScope.launch {
        var text: String? = null
        val read = fileService.read(uri) { source -> text = source.readUtf8() }
        val result = text?.takeIf { read }?.let(WardriveImport::fromGeoJson)
        val stored = result?.takeIf { it.packets.isNotEmpty() }?.let { repository.importSession(name, it.packets) }
        _imported.value =
            when {
                result == null -> WardriveImportOutcome.NotGeoJson
                result.packets.isEmpty() -> WardriveImportOutcome.Empty
                stored == null -> WardriveImportOutcome.Failed
                else -> WardriveImportOutcome.Stored(result.packets.size, result.skipped)
            }
    }

    val sessions: StateFlow<List<WardriveSession>> =
        repository.observeSessions().stateInWhileSubscribed(initialValue = emptyList())

    val activeSessionId: StateFlow<Long?> = repository.activeSessionId

    val lastFix: StateFlow<Location?> = repository.lastFix

    fun start(name: String) = viewModelScope.launch { repository.start(name) }

    fun stop() = viewModelScope.launch { repository.stop() }

    fun delete(sessionId: Long) = viewModelScope.launch { repository.deleteSession(sessionId) }

    private companion object {
        const val MAX_WALK_TEST_NODES = 60
    }
}

/** How a GeoJSON import ended. */
sealed interface WardriveImportOutcome {
    /** [packets] were stored; [skipped] features in the file were not packets this app wrote. */
    data class Stored(val packets: Int, val skipped: Int) : WardriveImportOutcome

    /** The file could not be read or is not a GeoJSON feature collection. */
    data object NotGeoJson : WardriveImportOutcome

    /** A feature collection without a single packet of ours. */
    data object Empty : WardriveImportOutcome

    /** The database refused the session; nothing was kept. */
    data object Failed : WardriveImportOutcome
}

/** One session: its packets, the per-transmitter estimates, the map filter and export. */
@Suppress("TooManyFunctions") // One small setter per map filter control; grouping them would only hide that.
@KoinViewModel
class WardriveSessionViewModel(
    @InjectedParam private val sessionId: Long,
    private val repository: WardriveRepository,
    private val fileService: FileService,
    nodeRepository: NodeRepository,
    jenCoreRawRepository: JenCoreRawRepository,
    dispatchers: CoroutineDispatchers,
) : ViewModel() {
    /** Rebuilt off the main thread; a burst of packets collapses into one rebuild of the newest list. */
    val view: StateFlow<WardriveSessionView> =
        repository
            .observePackets(sessionId)
            .conflate()
            .map { buildSessionView(it) }
            .flowOn(dispatchers.default)
            .stateInWhileSubscribed(initialValue = WardriveSessionView())

    /** The likely nodes behind each transmitter, most likely first; see [candidatesFor]. */
    val candidates: StateFlow<Map<WardriveSource, List<String>>> =
        combine(view, nodeRepository.nodeDBbyNum, jenCoreRawRepository.observeContacts()) { view, nodes, contacts ->
            view.sources.associate { summary ->
                summary.source to candidatesFor(summary.source, view.packets, nodes, summary.estimate, contacts)
            }
        }
            .conflate()
            .flowOn(dispatchers.default)
            .stateInWhileSubscribed(initialValue = emptyMap())

    val recording: StateFlow<Boolean> =
        repository.activeSessionId.map { it == sessionId }.stateInWhileSubscribed(initialValue = false)

    private val _filter = MutableStateFlow(WardriveFilter())
    val filter: StateFlow<WardriveFilter> = _filter.asStateFlow()

    private val _exported = MutableStateFlow<Boolean?>(null)

    /** Result of the last export: true saved, false failed, null nothing to report. */
    val exported: StateFlow<Boolean?> = _exported.asStateFlow()

    fun selectSource(source: WardriveSource?) = _filter.update { it.copy(source = source) }

    fun selectKind(kind: WardriveKind?) = _filter.update { it.copy(kind = kind) }

    fun selectHops(hops: HopFilter) = _filter.update { it.copy(hops = hops) }

    fun selectSfTier(sfTier: Int?) = _filter.update { it.copy(sfTier = sfTier) }

    fun selectColorBy(colorBy: WardriveColorBy) = _filter.update { it.copy(colorBy = colorBy) }

    fun setShowEstimates(show: Boolean) = _filter.update { it.copy(showEstimates = show) }

    fun setShowRough(show: Boolean) = _filter.update { it.copy(showRough = show) }

    fun clearExportResult() {
        _exported.value = null
    }

    fun exportCsv(uri: CommonUri) = export(uri) { sink -> sink.writeUtf8(WardriveExport.toCsv(packets())) }

    /** Every estimate goes into the file, rough ones marked as such, whatever the map filter shows. */
    fun exportGeoJson(uri: CommonUri) = export(uri) { sink ->
        val packets = packets()
        sink.writeUtf8(WardriveExport.toGeoJson(packets, buildSessionView(packets).estimates))
    }

    private suspend fun packets() = repository.getPackets(sessionId)

    private fun export(uri: CommonUri, write: suspend (BufferedSink) -> Unit) = viewModelScope.launch {
        _exported.value = fileService.write(uri) { sink -> write(sink) }
    }
}
