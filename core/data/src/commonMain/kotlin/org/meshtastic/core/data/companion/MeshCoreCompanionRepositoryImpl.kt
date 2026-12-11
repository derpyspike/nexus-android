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
package org.meshtastic.core.data.companion

import co.touchlab.kermit.Logger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.koin.core.annotation.Single
import org.meshtastic.core.common.di.ApplicationCoroutineScope
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.model.CompanionData
import org.meshtastic.core.model.CompanionProfile
import org.meshtastic.core.model.MeshCoreIdentity
import org.meshtastic.core.model.MeshCoreRegion
import org.meshtastic.core.model.MeshCoreShare
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.core.model.encodeRawTunnelChunks
import org.meshtastic.core.repository.CompanionSendResult
import org.meshtastic.core.repository.MeshCoreAdminStore
import org.meshtastic.core.repository.MeshCoreCompanionFile
import org.meshtastic.core.repository.MeshCoreCompanionRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.PacketHandler
import org.meshtastic.core.repository.RoomLogin
import org.meshtastic.core.repository.StoredMeshCoreIdentity
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.ToRadio
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

/**
 * The virtual companion, alive for the whole app: [receive] is fed every MeshCore frame the radio hears, and sends go
 * out through the raw tunnel. State is one JSON file shared by all radios, saved shortly after each change.
 */
@Single(binds = [MeshCoreCompanionRepository::class])
@Suppress("TooManyFunctions")
class MeshCoreCompanionRepositoryImpl(
    private val store: MeshCoreAdminStore,
    private val file: MeshCoreCompanionFile,
    private val packetHandler: PacketHandler,
    private val nodeRepository: NodeRepository,
    private val uiPrefs: UiPrefs,
    private val scope: ApplicationCoroutineScope,
) : MeshCoreCompanionRepository {
    private val lock = Mutex()
    private var engine: CompanionEngine? = null
    private var loadFailed = false
    private var sequence = 0
    private var saveJob: Job? = null

    private val _publicKeyHex = MutableStateFlow<String?>(null)
    private val _data = MutableStateFlow(CompanionData())
    private val _rooms = MutableStateFlow<Map<String, RoomLogin>>(emptyMap())

    override val publicKeyHex: StateFlow<String?> = _publicKeyHex.asStateFlow()
    override val data: StateFlow<CompanionData> = _data.asStateFlow()
    override val rooms: StateFlow<Map<String, RoomLogin>> = _rooms.asStateFlow()

    init {
        scope.launch { lock.withLock { engineLocked() } }
    }

    @Suppress("TooGenericExceptionCaught", "ReturnCount")
    private fun engineLocked(): CompanionEngine? {
        engine?.let {
            return it
        }
        if (loadFailed) return null
        val identity =
            try {
                store.identity()?.let {
                    MeshCoreIdentity.restore(it.publicKeyHex.decodeHex(), it.privateKeyHex.decodeHex())
                }
                    ?: MeshCoreIdentity.generate().also {
                        store.saveIdentity(StoredMeshCoreIdentity(it.publicKey.hex(), it.privateKey.hex()))
                    }
            } catch (e: Exception) {
                // Keys never go to the log.
                Logger.e { "MeshCore companion: identity unavailable (${e::class.simpleName})" }
                null
            }
        if (identity == null) {
            loadFailed = true
            return null
        }
        val saved =
            try {
                file.read()?.let { JSON.decodeFromString(CompanionData.serializer(), it) }
            } catch (e: Exception) {
                Logger.e { "MeshCore companion: saved data unreadable (${e::class.simpleName}), starting empty" }
                null
            }
        return CompanionEngine(
            identity,
            saved ?: CompanionData(),
            { nowMillis },
            { Uuid.random().toString() },
            { uiPrefs.meshCoreRegions.value.map(MeshCoreRegion::hashtag) },
        )
            .also {
                engine = it
                _publicKeyHex.value = it.publicKeyHex
                _data.value = it.data
            }
    }

    /** Runs [block] on the engine under the lock, then publishes and schedules a save when the data changed. */
    private suspend fun <T> withEngine(default: T, block: (CompanionEngine) -> T): T = lock.withLock {
        val engine = engineLocked() ?: return@withLock default
        val before = engine.data
        val result = block(engine)
        _rooms.value = engine.rooms
        if (engine.data != before) {
            _data.value = engine.data
            scheduleSave()
        }
        result
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            val text = JSON.encodeToString(CompanionData.serializer(), _data.value)
            runCatching { file.write(text) }
                .onFailure { Logger.e { "MeshCore companion: save failed (${it::class.simpleName})" } }
        }
    }

    private fun sendFrame(frame: ByteString): Boolean {
        sequence = sequence % MAX_SEQUENCE + 1
        val chunks = encodeRawTunnelChunks(RawTunnelKind.MESHCORE, sequence, frame)
        if (chunks.isEmpty()) return false
        return chunks.all { chunk ->
            val packet = MeshPacket.Builder().also { it.encrypted = chunk }.build()
            packetHandler.trySendToRadio(ToRadio.Builder().also { it.packet = packet }.build())
        }
    }

    private fun dispatch(send: CompanionSend): Boolean {
        val ok = sendFrame(send.frame)
        val retry = send.retry
        if (retry != null) {
            if (!ok) {
                scope.launch { withEngine(Unit) { it.notSent(retry.messageId) } }
            } else {
                scope.launch {
                    delay(retry.afterMillis)
                    val next = withEngine(null) { it.retry(retry) }
                    next?.let(::dispatch)
                }
            }
        }
        return ok
    }

    private fun CompanionEngine.Built.dispatched(): CompanionSendResult = when (this) {
        is CompanionEngine.Built.Refused -> reason

        is CompanionEngine.Built.Ok ->
            if (dispatch(send)) CompanionSendResult.SENT else CompanionSendResult.NOT_SENT
    }

    override suspend fun receive(packet: RawTunnelPacket) {
        if (packet.kind != RawTunnelKind.MESHCORE) return
        val answers = withEngine(emptyList()) { it.receive(packet) }
        answers.forEach(::dispatch)
    }

    override suspend fun setProfile(profile: CompanionProfile) {
        withEngine(Unit) { engine -> engine.setData { it.copy(profile = profile) } }
    }

    override suspend fun sendAdvert(flood: Boolean): CompanionSendResult {
        // Meshtastic keeps 1e-7 degrees, MeshCore adverts carry microdegrees.
        val node = nodeRepository.ourNodeInfo.value?.takeIf { it.validPosition != null }
        val latitudeI = node?.let { (it.latitude * MICRODEGREES).roundToInt() }
        val longitudeI = node?.let { (it.longitude * MICRODEGREES).roundToInt() }
        val built =
            withEngine<CompanionEngine.Built?>(null) { it.advert(flood, latitudeI, longitudeI) }
                ?: return CompanionSendResult.NO_IDENTITY
        return built.dispatched()
    }

    override suspend fun sendText(contactKeyHex: String, text: String): CompanionSendResult =
        withEngine<CompanionEngine.Built?>(null) { it.text(contactKeyHex, text) }?.dispatched()
            ?: CompanionSendResult.NO_IDENTITY

    override suspend fun sendChannel(channelKeyHex: String, text: String): CompanionSendResult =
        withEngine<CompanionEngine.Built?>(null) { it.channelText(channelKeyHex, text) }?.dispatched()
            ?: CompanionSendResult.NO_IDENTITY

    override suspend fun loginRoom(contactKeyHex: String, password: String): CompanionSendResult {
        val result =
            withEngine<CompanionEngine.Built?>(null) { it.roomLogin(contactKeyHex, password) }?.dispatched()
                ?: CompanionSendResult.NO_IDENTITY
        if (result == CompanionSendResult.SENT) {
            scope.launch {
                delay(ROOM_LOGIN_TIMEOUT_MS)
                withEngine(Unit) { it.roomTimedOut(contactKeyHex) }
            }
        }
        return result
    }

    override suspend fun addShared(share: MeshCoreShare): Boolean = withEngine(false) { it.addShared(share) }

    override suspend fun removeContact(publicKeyHex: String) = withEngine(Unit) { engine ->
        engine.setData { data -> data.copy(contacts = data.contacts.filterNot { it.publicKeyHex == publicKeyHex }) }
    }

    override suspend fun setFavourite(publicKeyHex: String, favourite: Boolean) = withEngine(Unit) { engine ->
        engine.setData { data ->
            data.copy(
                contacts =
                data.contacts.map {
                    if (it.publicKeyHex == publicKeyHex) it.copy(favourite = favourite) else it
                },
            )
        }
    }

    override suspend fun resetPath(publicKeyHex: String) = withEngine(Unit) { engine ->
        engine.setData { data ->
            data.copy(
                contacts =
                data.contacts.map {
                    if (it.publicKeyHex == publicKeyHex) {
                        it.copy(outPathLength = null, outPathHex = null)
                    } else {
                        it
                    }
                },
            )
        }
    }

    override suspend fun addChannel(name: String, keyHex: String): Boolean =
        withEngine(false) { it.addChannel(name, keyHex) }

    override suspend fun removeChannel(keyHex: String) = withEngine(Unit) { engine ->
        engine.setData { data -> data.copy(channels = data.channels.filterNot { it.keyHex == keyHex }) }
    }

    override suspend fun setChannelRegion(keyHex: String, region: String?) = withEngine(Unit) { engine ->
        engine.setData { data ->
            data.copy(
                channels = data.channels.map { if (it.keyHex == keyHex) it.copy(regionScope = region) else it },
            )
        }
    }

    override suspend fun setContactRegion(publicKeyHex: String, region: String?) = withEngine(Unit) { engine ->
        engine.setData { data ->
            data.copy(
                contacts =
                data.contacts.map { if (it.publicKeyHex == publicKeyHex) it.copy(regionScope = region) else it },
            )
        }
    }

    override suspend fun markRead(conversation: String) = withEngine(Unit) { engine ->
        engine.setData { data -> data.copy(lastRead = data.lastRead + (conversation to nowMillis)) }
    }

    override suspend fun clearConversation(conversation: String) = withEngine(Unit) { engine ->
        engine.setData { data -> data.copy(messages = data.messages.filterNot { it.conversation == conversation }) }
    }

    private companion object {
        const val MAX_SEQUENCE = 255
        const val SAVE_DELAY_MS = 1_000L
        const val ROOM_LOGIN_TIMEOUT_MS = 45_000L
        const val MICRODEGREES = 1_000_000.0
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
