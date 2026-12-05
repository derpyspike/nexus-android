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
package org.meshtastic.feature.node.jencore.trace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.MeshCoreTrace
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.repository.JenCoreRawRepository
import org.meshtastic.core.repository.PacketHandler
import org.meshtastic.feature.node.jencore.RawFrameSender
import org.meshtastic.feature.node.model.jenCoreTracePathOrNull
import kotlin.random.Random

/**
 * MeshCore TRACE made by the app itself: it builds the frame, sends it through the radio's raw tunnel and follows the
 * copies the repeaters pass on, so RAW mode must be on and the radio on the MeshCore frequency.
 */
@KoinViewModel
class JenCoreTraceViewModel(rawRepository: JenCoreRawRepository, packetHandler: PacketHandler) : ViewModel() {
    private val sender = RawFrameSender(packetHandler)
    private val _run = MutableStateFlow<TraceRun?>(null)
    private var timeout: Job? = null

    /** The trace on screen, or null when none is open. */
    val run: StateFlow<TraceRun?> = _run.asStateFlow()

    init {
        viewModelScope.launch {
            rawRepository.incomingFrames.collect { packet ->
                if (packet.kind != RawTunnelKind.MESHCORE) return@collect
                val echo = MeshCoreTrace.read(packet.frame) ?: return@collect
                _run.update { it?.heard(echo, packet.rssi, packet.snr, packet.receivedDate) }
            }
        }
    }

    /** Sends a trace along [hashes] and opens it as [title]. False when the path cannot be a TRACE. */
    fun start(title: String, hashes: List<ByteString>): Boolean {
        val tag = Random.nextLong(1, TAG_LIMIT)
        val frame = MeshCoreTrace.frame(tag, hashes) ?: return false
        timeout?.cancel()
        val sent = sender.send(frame)
        val run = TraceRun(title = title, tag = tag, hashes = hashes, sentAt = nowMillis)
        _run.value = if (sent) run else run.copy(state = TraceState.NOT_SENT)
        if (sent) {
            timeout = viewModelScope.launch {
                delay(timeoutFor(hashes.size))
                _run.update { current -> current?.takeIf { it.tag == tag }?.timedOut() ?: current }
            }
        }
        return true
    }

    /** A there-and-back trace to the repeater or room server [contact], along the path its advert came by. */
    fun traceContact(contact: RawTunnelContact) =
        start(contact.name, MeshCoreTrace.roundTrip(contact.publicKey, contact.pathHashes))

    /** A one-hop there-and-back trace to a repeater heard directly, such as one that answered a discovery. */
    fun traceNeighbour(title: String, publicKey: ByteString) =
        start(title, MeshCoreTrace.roundTrip(publicKey, emptyList()))

    /** A trace along hashes typed as hex, [hashSize] bytes each; ignored when the text is not such a path. */
    fun traceManual(hashSize: Int, pathHex: String) {
        val hex = jenCoreTracePathOrNull(pathHex, hashSize) ?: return
        val bytes = hex.decodeHex()
        val hashes = (0 until bytes.size / hashSize).map { bytes.substring(it * hashSize, (it + 1) * hashSize) }
        start(hex, hashes)
    }

    /** Sends the open trace again with a new tag. */
    fun retry() {
        val current = _run.value ?: return
        start(current.title, current.hashes)
    }

    fun close() {
        timeout?.cancel()
        _run.value = null
    }

    private companion object {
        const val TAG_LIMIT = 0xFFFFFFFFL
        const val BASE_TIMEOUT_MS = 10_000L
        const val PER_HOP_TIMEOUT_MS = 4_000L
        const val MAX_TIMEOUT_MS = 90_000L

        // Each repeater waits its retransmit delay before passing a TRACE on, so a longer path gets more time.
        fun timeoutFor(hops: Int): Long = (BASE_TIMEOUT_MS + hops * PER_HOP_TIMEOUT_MS).coerceAtMost(MAX_TIMEOUT_MS)
    }
}
