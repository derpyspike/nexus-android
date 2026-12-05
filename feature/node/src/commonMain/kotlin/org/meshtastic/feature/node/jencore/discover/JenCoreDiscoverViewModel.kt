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
package org.meshtastic.feature.node.jencore.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.model.MESHCORE_KNOWN_REGIONS
import org.meshtastic.core.model.MeshCoreDiscover
import org.meshtastic.core.model.MeshCoreRegion
import org.meshtastic.core.model.MeshCoreRegionScanner
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.meshCoreRegionsWith
import org.meshtastic.core.repository.JenCoreRawRepository
import org.meshtastic.core.repository.PacketHandler
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.feature.node.jencore.RawFrameSender
import kotlin.random.Random

/**
 * Finds what is around: repeaters in direct range (a MeshCore discovery request the app sends itself through the raw
 * tunnel) and the regions behind the scoped floods already heard (names tried against their transport codes).
 */
@KoinViewModel
class JenCoreDiscoverViewModel(
    private val rawRepository: JenCoreRawRepository,
    packetHandler: PacketHandler,
    private val uiPrefs: UiPrefs,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {
    private val sender = RawFrameSender(packetHandler)
    private val _repeaters = MutableStateFlow<RepeaterDiscovery?>(null)
    private val _regions = MutableStateFlow<RegionScanState?>(null)
    private var listening: Job? = null
    private var scanning: Job? = null

    /** The open repeater discovery, or null when none is open. */
    val repeaters: StateFlow<RepeaterDiscovery?> = _repeaters.asStateFlow()

    /** The open region scan, or null when none is open. */
    val regions: StateFlow<RegionScanState?> = _regions.asStateFlow()

    /** Region names the user saved; every scoped flood is checked against them as well as the built-in ones. */
    val savedRegions: StateFlow<List<String>> = uiPrefs.meshCoreRegions

    init {
        viewModelScope.launch {
            rawRepository.incomingFrames.collect { packet ->
                if (packet.kind != RawTunnelKind.MESHCORE) return@collect
                val answer = MeshCoreDiscover.readAnswer(packet.frame) ?: return@collect
                _repeaters.update { it?.heard(answer, packet.rssi, packet.snr, packet.receivedDate) }
            }
        }
    }

    /** Asks every repeater in direct range to answer, then listens for [LISTEN_MILLIS]. */
    fun discoverRepeaters() {
        val tag = Random.nextLong(1, TAG_LIMIT)
        listening?.cancel()
        val sent = sender.send(MeshCoreDiscover.request(tag))
        val state = if (sent) DiscoverState.LISTENING else DiscoverState.NOT_SENT
        _repeaters.value = RepeaterDiscovery(tag = tag, sentAt = nowMillis, state = state)
        if (sent) {
            listening = viewModelScope.launch {
                delay(LISTEN_MILLIS)
                _repeaters.update { current -> current?.takeIf { it.tag == tag }?.finished() ?: current }
            }
        }
    }

    fun closeRepeaters() {
        listening?.cancel()
        _repeaters.value = null
    }

    /** Scans the stored raw packets for regions, trying [typedName] (if any) and earlier typed names first. */
    fun scanRegions(typedName: String? = null) {
        val previous = _regions.value
        val typed =
            (previous?.typed.orEmpty() + listOfNotNull(typedName?.let(::regionName)))
                .filter { it.length > 1 }
                .distinct()
        _regions.value = RegionScanState(running = true, result = previous?.result, typed = typed)
        scanning?.cancel()
        scanning = viewModelScope.launch {
            val frames =
                rawRepository
                    .observePackets()
                    .first()
                    .filter { it.kind == RawTunnelKind.MESHCORE }
                    .mapNotNull {
                        it.meshCore
                    }
            val known = meshCoreRegionsWith(uiPrefs.meshCoreRegions.value)
            val result = withContext(dispatchers.default) { MeshCoreRegionScanner.scan(frames, known, typed) }
            _regions.value = RegionScanState(running = false, result = result, typed = typed)
        }
    }

    /** Keeps [names] so packets and chat show them from now on; the built-in regions need no saving. */
    fun saveRegions(names: List<String>) {
        val builtIn = MESHCORE_KNOWN_REGIONS.map { it.name }.toSet()
        val added = names.map(::regionName).filter { it !in builtIn }
        uiPrefs.setMeshCoreRegions((uiPrefs.meshCoreRegions.value + added).distinct())
    }

    fun forgetRegion(name: String) {
        uiPrefs.setMeshCoreRegions(uiPrefs.meshCoreRegions.value - name)
    }

    fun closeRegions() {
        scanning?.cancel()
        _regions.value = null
    }

    private companion object {
        const val TAG_LIMIT = 0xFFFFFFFFL

        // A repeater waits a random delay (its retransmit delay × 4) before answering, so give them time.
        const val LISTEN_MILLIS = 30_000L

        fun regionName(text: String): String = MeshCoreRegion.hashtag(text.trim()).name
    }
}
