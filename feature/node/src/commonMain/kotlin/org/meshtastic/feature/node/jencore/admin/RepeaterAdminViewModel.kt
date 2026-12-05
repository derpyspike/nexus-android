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
package org.meshtastic.feature.node.jencore.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.decodeHex
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.common.util.nowSeconds
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.model.MeshCoreIdentity
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.repository.JenCoreRawRepository
import org.meshtastic.core.repository.MeshCoreAdminStore
import org.meshtastic.core.repository.PacketHandler
import org.meshtastic.core.repository.StoredMeshCoreIdentity
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.UiText
import org.meshtastic.core.resources.meshcore_admin_not_sent
import org.meshtastic.core.ui.util.SnackbarManager
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed
import org.meshtastic.feature.node.jencore.RawFrameSender

/** Whether the app's own MeshCore identity is ready to use. */
sealed interface AdminIdentity {
    data object Loading : AdminIdentity

    data class Ready(val publicKeyHex: String) : AdminIdentity

    /** The encrypted store or the random source failed, so there is no identity to sign in with. */
    data object Unavailable : AdminIdentity
}

/**
 * Remote admin of MeshCore repeaters and room servers through the connected radio's raw tunnel: the app signs in with
 * its own MeshCore identity, asks for status and runs CLI commands. Frames go out through the radio as JRAW packets and
 * answers come back through the same tunnel, so RAW mode must be on.
 */
@KoinViewModel
class RepeaterAdminViewModel(
    private val store: MeshCoreAdminStore,
    rawRepository: JenCoreRawRepository,
    packetHandler: PacketHandler,
    private val dispatchers: CoroutineDispatchers,
    private val snackbarManager: SnackbarManager,
    private val resolveUiText: suspend (UiText) -> String = { it.resolve() },
) : ViewModel() {
    private val sender = RawFrameSender(packetHandler)
    private val engine = MutableStateFlow<RepeaterAdminEngine?>(null)
    private val _identity = MutableStateFlow<AdminIdentity>(AdminIdentity.Loading)
    private val _trusted = MutableStateFlow<Set<String>>(emptySet())

    val identity: StateFlow<AdminIdentity> = _identity.asStateFlow()

    /** Repeater keys the user confirmed before the first login. */
    val trusted: StateFlow<Set<String>> = _trusted.asStateFlow()

    val sessions: StateFlow<Map<String, RepeaterSession>> =
        engine
            .flatMapLatest { it?.sessions ?: flowOf(emptyMap()) }
            .map { it }
            .stateInWhileSubscribed(initialValue = emptyMap())

    init {
        viewModelScope.launch {
            val loaded = withContext(dispatchers.io) { loadIdentity() }
            if (loaded == null) {
                _identity.value = AdminIdentity.Unavailable
                return@launch
            }
            _trusted.value =
                withContext(dispatchers.io) { runCatching { store.trustedKeys() }.getOrDefault(emptySet()) }
            engine.value = RepeaterAdminEngine(loaded, RisingClock { nowSeconds }, nowMillis = { nowMillis })
            _identity.value = AdminIdentity.Ready(loaded.publicKey.hex())
        }
        viewModelScope.launch {
            rawRepository.incomingFrames.collect { packet ->
                if (packet.kind == RawTunnelKind.MESHCORE) engine.value?.receive(packet.frame)
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun loadIdentity(): MeshCoreIdentity? = try {
        store.identity()?.let { stored ->
            MeshCoreIdentity.restore(stored.publicKeyHex.decodeHex(), stored.privateKeyHex.decodeHex())
        }
            ?: MeshCoreIdentity.generate().also {
                store.saveIdentity(StoredMeshCoreIdentity(it.publicKey.hex(), it.privateKey.hex()))
            }
    } catch (e: Exception) {
        // Keys never go to the log; only that the store failed.
        Logger.e { "MeshCore admin: identity unavailable (${e::class.simpleName})" }
        null
    }

    /** Opens the session for [contact]; false when its key is unusable or the identity is not ready. */
    fun open(contact: RawTunnelContact): Boolean = engine.value?.open(contact) ?: false

    fun trust(keyHex: String) {
        _trusted.value += keyHex
        viewModelScope.launch(dispatchers.io) { runCatching { store.trust(keyHex) } }
    }

    fun login(keyHex: String, password: String) = dispatch(engine.value?.login(keyHex, password))

    fun requestStatus(keyHex: String) = dispatch(engine.value?.requestStatus(keyHex))

    fun sendCli(keyHex: String, command: String) = dispatch(engine.value?.cli(keyHex, command))

    fun query(keyHex: String, query: GuestQuery) = dispatch(engine.value?.query(keyHex, query))

    private fun dispatch(send: AdminSend?) {
        send ?: return
        if (!sender.send(send.frame)) {
            engine.value?.timeOut(send.keyHex, send.wait)
            viewModelScope.launch {
                snackbarManager.showSnackbar(resolveUiText(UiText.Resource(Res.string.meshcore_admin_not_sent)))
            }
            return
        }
        viewModelScope.launch {
            delay(timeoutFor(send.wait))
            engine.value?.timeOut(send.keyHex, send.wait)
        }
    }

    private companion object {
        // A flood login crosses the mesh twice and the repeater waits before answering, so it gets the longest wait.
        const val LOGIN_TIMEOUT_MS = 45_000L
        const val REQUEST_TIMEOUT_MS = 30_000L

        fun timeoutFor(wait: AdminWait): Long =
            if (wait.kind == AdminWait.Kind.LOGIN) LOGIN_TIMEOUT_MS else REQUEST_TIMEOUT_MS
    }
}
