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
package org.meshtastic.core.data.repository

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single
import org.meshtastic.core.common.di.ServiceScope
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.database.DatabaseProvider
import org.meshtastic.core.database.entity.WardriveSessionEntity
import org.meshtastic.core.database.entity.asEntity
import org.meshtastic.core.database.entity.asExternalModel
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.model.MeshCoreFrameInfo
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.util.decodeOrNull
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSession
import org.meshtastic.core.repository.Location
import org.meshtastic.core.repository.LocationRepository
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.WardriveRepository
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.RouteDiscovery

@Single
class WardriveRepositoryImpl(
    private val dbManager: DatabaseProvider,
    private val locationRepository: LocationRepository,
    private val dispatchers: CoroutineDispatchers,
    private val scope: ServiceScope,
    private val nodeRepository: Lazy<NodeRepository>,
) : WardriveRepository {
    private val _activeSessionId = MutableStateFlow<Long?>(null)
    override val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    private val _lastFix = MutableStateFlow<Location?>(null)
    override val lastFix: StateFlow<Location?> = _lastFix.asStateFlow()

    private val lifecycle = Mutex()
    private var locationJob: Job? = null

    override fun observeSessions(): Flow<List<WardriveSession>> = dbManager
        .observeCurrentDb { it.wardriveDao().observeSessions() }
        .map { rows -> rows.map { WardriveSession(it.id, it.name, it.startedAt, it.endedAt, it.packetCount) } }
        .flowOn(dispatchers.io)

    override fun observePackets(sessionId: Long): Flow<List<WardrivePacket>> = dbManager
        .observeCurrentDb { it.wardriveDao().observePackets(sessionId) }
        .map { rows -> rows.map { it.asExternalModel() } }
        .flowOn(dispatchers.io)

    override suspend fun getPackets(sessionId: Long): List<WardrivePacket> = withContext(dispatchers.io) {
        dbManager.withDb { db -> db.wardriveDao().getPackets(sessionId).map { it.asExternalModel() } }.orEmpty()
    }

    override suspend fun start(name: String): Long? = lifecycle.withLock {
        _activeSessionId.value?.let {
            return@withLock it
        }
        val id =
            withContext(dispatchers.io) {
                dbManager.withDb { db ->
                    // A session left open by a process that died while recording would otherwise look live forever.
                    db.wardriveDao().closeOpenSessions()
                    db.wardriveDao().insertSession(WardriveSessionEntity(name = name, startedAt = nowMillis))
                }
            } ?: return@withLock null
        _lastFix.value = null
        locationJob = scope.launch {
            locationRepository
                .getLocations(LocationRepository.TRACKING_INTERVAL_MILLIS)
                .catch { Logger.w(it) { "Wardrive location updates stopped" } }
                .collect { _lastFix.value = it }
        }
        _activeSessionId.value = id
        id
    }

    override suspend fun stop() = lifecycle.withLock {
        val id = _activeSessionId.value ?: return@withLock
        _activeSessionId.value = null
        locationJob?.cancel()
        locationJob = null
        _lastFix.value = null
        withContext(dispatchers.io) { dbManager.withDb { it.wardriveDao().endSession(id, nowMillis) } }
        Unit
    }

    override suspend fun deleteSession(sessionId: Long) {
        if (_activeSessionId.value == sessionId) stop()
        withContext(dispatchers.io) { dbManager.withDb { it.wardriveDao().deleteSession(sessionId) } }
    }

    override suspend fun importSession(name: String, packets: List<WardrivePacket>): Long? =
        withContext(dispatchers.io) {
            if (packets.isEmpty()) return@withContext null
            val started = packets.minOf { it.time }
            val ended = packets.maxOf { it.time }
            dbManager.withDb { db ->
                val dao = db.wardriveDao()
                val id = dao.insertSession(WardriveSessionEntity(name = name, startedAt = started, endedAt = ended))
                var complete = false
                try {
                    packets.chunked(IMPORT_CHUNK).forEach { chunk ->
                        dao.insertPackets(chunk.map { it.copy(id = 0, sessionId = id).asEntity() })
                    }
                    complete = true
                } catch (e: CancellationException) {
                    throw e
                } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                    Logger.w(e) { "Wardrive import failed; removing session $id" }
                } finally {
                    // Half a session would look like a complete one; take it out again, even when cancelled.
                    if (!complete) withContext(NonCancellable) { dao.deleteSession(id) }
                }
                id.takeIf { complete }
            }
        }

    override fun record(log: MeshLog, meshCore: MeshCoreFrameInfo?, rawKind: RawTunnelKind?) {
        val sessionId = _activeSessionId.value ?: return
        val now = nowMillis
        val ourNodeNum = nodeRepository.value.ourNodeInfo.value?.num
        val packet = toWardrivePacket(log, meshCore, sessionId, now, _lastFix.value, rawKind, ourNodeNum) ?: return
        scope.launch(dispatchers.io) {
            try {
                dbManager.withDb { it.wardriveDao().insertPacket(packet.asEntity()) }
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // The session row is gone, e.g. the app switched to another radio's database. Keep the receive
                // pipeline alive and stop offering packets to a session that cannot take them.
                Logger.w(e) { "Wardrive insert failed; stopping session $sessionId" }
                _activeSessionId.compareAndSet(sessionId, null)
            }
        }
    }

    internal companion object {
        private const val JRAW_TYPE = "JRAW"
        private const val IMPORT_CHUNK = 500
        private const val SNR_UNKNOWN = -128
        private const val QUARTER_DB = 4f

        /**
         * How the sender of [packet] heard this node, when [packet] is the reply to a traceroute this node asked for
         * and no relay was involved on the way out: then the one SNR figure in it is the one the sender measured on our
         * request. With a relay in between the figure next to the sender is about the relay, so nothing is returned.
         */
        fun directReplySnr(packet: MeshPacket?, ourNodeNum: Int?): Float? {
            val decoded = packet?.decoded
            val isReplyToUs =
                decoded != null &&
                    ourNodeNum != null &&
                    packet.to == ourNodeNum &&
                    decoded.portnum == PortNum.TRACEROUTE_APP &&
                    !decoded.want_response
            if (!isReplyToUs) return null
            val route = RouteDiscovery.ADAPTER.decodeOrNull(decoded.payload, Logger)
            val direct = route != null && route.route.isEmpty() && route.snr_towards.size == 1
            return route?.snr_towards?.firstOrNull()?.takeIf { direct && it != SNR_UNKNOWN }?.let { it / QUARTER_DB }
        }

        private const val PACKET_TYPE = "Packet"

        /**
         * The row to store for [log], or null when it is not a radio reception: packets that came over MQTT, packets
         * this node sent itself, and Meshtastic packets without an RSSI reading say nothing about coverage.
         */
        fun toWardrivePacket(
            log: MeshLog,
            meshCore: MeshCoreFrameInfo?,
            sessionId: Long,
            now: Long,
            fix: Location?,
            rawKind: RawTunnelKind? = null,
            ourNodeNum: Int? = null,
        ): WardrivePacket? {
            val packet = log.fromRadio.packet
            val isRaw = log.message_type == JRAW_TYPE
            val rssi = log.rssi?.takeIf { it != 0 }
            val heardOnRadio =
                when {
                    isRaw -> true
                    log.message_type != PACKET_TYPE || packet == null -> false
                    packet.via_mqtt == true || log.fromNum == MeshLog.NODE_NUM_LOCAL -> false
                    else -> rssi != null
                }
            if (!heardOnRadio) return null
            val hopStart = packet?.hop_start?.takeIf { !isRaw && (it != 0 || (packet.decoded?.bitfield ?: 0) != 0) }
            val hopLimit = packet?.hop_limit?.takeIf { hopStart != null }
            return WardrivePacket(
                sessionId = sessionId,
                time = now,
                latitude = fix?.latitude,
                longitude = fix?.longitude,
                altitude = fix?.mslAltitudeMeters ?: fix?.altitudeMeters,
                accuracy = fix?.accuracyMeters,
                speed = fix?.speedMetersPerSecond,
                bearing = fix?.bearingDegrees,
                fixAgeMillis = fix?.let { now - it.timeMillis },
                kind =
                when {
                    !isRaw -> WardriveKind.MESHTASTIC
                    rawKind == RawTunnelKind.RNODE -> WardriveKind.RNODE
                    else -> WardriveKind.JENCORE
                },
                fromNum = if (isRaw) 0 else packet?.from ?: 0,
                toNum = if (isRaw) 0 else packet?.to ?: 0,
                packetId = if (isRaw) 0 else packet?.id ?: 0,
                portNum = log.portNum,
                channel = log.channel,
                encrypted = log.encrypted,
                relayNode = packet?.relay_node?.takeIf { !isRaw && it != 0 },
                hopStart = hopStart,
                hopLimit = hopLimit,
                hopsAway =
                if (hopStart != null && hopLimit != null && hopLimit <= hopStart) hopStart - hopLimit else null,
                rssi = rssi ?: log.rssi,
                snr = log.snr,
                remoteSnr = if (isRaw) null else directReplySnr(packet, ourNodeNum),
                frequencyError = log.frequencyError,
                codingRate = log.codingRate,
                sfTier = log.sfTier,
                jcRoute = meshCore?.routeType,
                jcPayload = meshCore?.payloadType,
                jcPath = meshCore?.pathHex,
                jcPathHashSize = meshCore?.pathHashSize,
                jcSender = meshCore?.senderHash?.hex(),
                jcName = meshCore?.nodeName,
            )
        }
    }
}
