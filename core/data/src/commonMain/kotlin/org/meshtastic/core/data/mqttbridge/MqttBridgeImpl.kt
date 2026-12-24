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
package org.meshtastic.core.data.mqttbridge

import co.touchlab.kermit.Logger
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okio.ByteString
import org.koin.core.annotation.Single
import org.meshtastic.core.common.BuildConfigProvider
import org.meshtastic.core.common.di.ApplicationCoroutineScope
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.common.util.safeCatching
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.network.repository.MqttEndpointUnsupportedException
import org.meshtastic.core.network.repository.isCredentialRejection
import org.meshtastic.core.network.repository.isOpenableHere
import org.meshtastic.core.network.repository.mqttTlsConfig
import org.meshtastic.core.network.repository.mqttTransportFactory
import org.meshtastic.core.network.repository.resolveEndpoint
import org.meshtastic.core.repository.MqttBridge
import org.meshtastic.core.repository.MqttBridgeConfig
import org.meshtastic.core.repository.MqttBridgePrefs
import org.meshtastic.core.repository.MqttBridgeState
import org.meshtastic.core.repository.MqttBridgeStatus
import org.meshtastic.core.repository.NodeRepository
import org.meshtastic.core.repository.RadioConfigRepository
import org.meshtastic.mqtt.ConnectionState
import org.meshtastic.mqtt.MqttClient
import org.meshtastic.mqtt.MqttEndpoint
import org.meshtastic.mqtt.MqttException
import org.meshtastic.mqtt.MqttLogLevel
import org.meshtastic.mqtt.MqttMessage
import org.meshtastic.mqtt.QoS
import org.meshtastic.proto.ChannelSet
import org.meshtastic.proto.Config
import org.meshtastic.proto.LocalConfig
import org.meshtastic.proto.LocalModuleConfig
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.MqttClientProxyMessage
import kotlin.uuid.Uuid
import org.meshtastic.core.model.Channel as MeshChannel

/**
 * The phone as a Muxtastic-style MQTT gateway. Everything the radio hands over goes through one queue and is handled in
 * order, as Muxtastic sees it: the decoded copy of a packet arrives before the node's proxy copy of it.
 *
 * Paths (each off unless its switch is on, all gated on [MqttBridgeConfig.enabled]):
 * - proxy relay: the node's client proxy messages, topic and payload as they are;
 * - raw gateway: every LoRa packet as a `ServiceEnvelope` on `raw/{region}/!{sender}`;
 * - standard mirror: the same on `msh/{region}/2/e/{channel}/!{gateway}`;
 * - JRAW feeds: reassembled Nexus tunnel frames on `jencore/`, `jenrnode/` and `adsb/`.
 *
 * It never subscribes and never hands anything back to the radio: Muxtastic's downlink stays Muxtastic's.
 */
@Suppress("TooManyFunctions", "ReturnCount")
@Single(binds = [MqttBridge::class])
class MqttBridgeImpl(
    private val prefs: MqttBridgePrefs,
    radioConfigRepository: RadioConfigRepository,
    nodeRepository: NodeRepository,
    private val buildConfigProvider: BuildConfigProvider,
    private val dispatchers: CoroutineDispatchers,
    private val scope: ApplicationCoroutineScope,
) : MqttBridge {

    private sealed interface Event {
        class Packet(val packet: MeshPacket, val myNodeNum: Int) : Event

        class Frame(val kind: RawTunnelKind, val frame: ByteString, val gatewayNum: Int) : Event

        class Proxy(val message: MqttClientProxyMessage) : Event
    }

    private val events =
        Channel<Event>(
            capacity = QUEUE_CAPACITY,
            onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
        )
    private val _status = MutableStateFlow(MqttBridgeStatus())
    override val status: StateFlow<MqttBridgeStatus> = _status.asStateFlow()

    private val myNodeNum = nodeRepository.myNodeInfo.map { it?.myNodeNum }.distinctUntilChanged()
    private val channelSet =
        radioConfigRepository.channelSetFlow.stateIn(scope, SharingStarted.Eagerly, ChannelSet.Builder().build())
    private val localConfig =
        radioConfigRepository.localConfigFlow.stateIn(scope, SharingStarted.Eagerly, LocalConfig.Builder().build())
    private val moduleConfig =
        radioConfigRepository.moduleConfigFlow.stateIn(
            scope,
            SharingStarted.Eagerly,
            LocalModuleConfig.Builder().build(),
        )

    /** The live connection and the settings it was made with; null while off or not connected yet. */
    private class Session(val config: MqttBridgeConfig, val nodeNum: Int, val client: MqttClient)

    @kotlin.concurrent.Volatile private var session: Session? = null

    // Touched only by the queue's single consumer.
    private val gatewayIds = RecentKeys<Int>(ID_WINDOW_MS, ID_CAPACITY)
    private val proxyIds = RecentKeys<Int>(ID_WINDOW_MS, ID_CAPACITY)
    private val notOkPackets = RecentKeys<Long>(ID_WINDOW_MS, ID_CAPACITY)
    private val recentPublishes = RecentKeys<Int>(ECHO_WINDOW_MS, ECHO_CAPACITY)
    private var observedRegion: String? = null

    init {
        scope.launch(dispatchers.default) {
            combine(prefs.config, myNodeNum) { config, node -> config to node }
                .distinctUntilChanged()
                .collectLatest { (config, node) -> runSession(config, node) }
        }
        scope.launch(dispatchers.default) {
            for (event in events) {
                safeCatching { handle(event) }.onFailure { Logger.w(it) { "MQTT bridge: event failed" } }
            }
        }
    }

    override fun onMeshPacket(packet: MeshPacket, myNodeNum: Int) {
        if (prefs.config.value.enabled) events.trySend(Event.Packet(packet, myNodeNum))
    }

    override fun onRawTunnelFrame(kind: RawTunnelKind, frame: ByteString, gatewayNum: Int) {
        if (prefs.config.value.enabled) events.trySend(Event.Frame(kind, frame, gatewayNum))
    }

    override fun onProxyMessage(message: MqttClientProxyMessage) {
        if (prefs.config.value.enabled) events.trySend(Event.Proxy(message))
    }

    // region connection

    @Suppress("LongMethod", "ReturnCount")
    private suspend fun runSession(config: MqttBridgeConfig, node: Int?) {
        session = null
        if (!config.enabled) {
            _status.value = MqttBridgeStatus()
            return
        }
        if (node == null) {
            _status.update { it.copy(state = MqttBridgeState.WAITING_FOR_NODE, error = null) }
            return
        }
        val clientId =
            bridgeClientId(
                version = buildConfigProvider.versionName.substringBefore('-'),
                name = config.clientName,
                nodeNum = node,
                random12 = Uuid.random().toHexString().take(RANDOM_ID_LENGTH),
            )
        val endpoint = safeCatching { endpointOf(config) }.getOrNull()
        if (endpoint == null || !endpoint.isOpenableHere()) {
            _status.update {
                it.copy(
                    state = MqttBridgeState.FAILED,
                    clientId = clientId,
                    error = MqttEndpointUnsupportedException().message,
                )
            }
            return
        }
        val client =
            MqttClient(clientId) {
                transportFactory = mqttTransportFactory(mqttTlsConfig())
                keepAliveSeconds = config.keepaliveSeconds
                autoReconnect = true
                if (config.username.isNotEmpty()) username = config.username
                if (config.password.isNotEmpty()) password(config.password)
                logLevel = if (buildConfigProvider.isDebug) MqttLogLevel.DEBUG else MqttLogLevel.WARN
            }
        _status.update { it.copy(state = MqttBridgeState.CONNECTING, clientId = clientId, error = null) }
        val stateJob =
            scope.launch(dispatchers.default) {
                client.connectionState.collect { state ->
                    _status.update { it.copy(state = state.toBridgeState(it.state)) }
                }
            }
        try {
            var wait = FIRST_RETRY_MS
            while (true) {
                val result = safeCatching { client.connect(endpoint) }
                val failure = result.exceptionOrNull()
                when {
                    result.isSuccess -> break

                    failure is MqttException.ConnectionRejected && failure.isCredentialRejection() -> {
                        Logger.w { "MQTT bridge: the broker refused the login (${failure.reasonCode})" }
                        _status.update { it.copy(state = MqttBridgeState.FAILED, error = failure.reasonCode.name) }
                        stateJob.cancel()
                        return
                    }

                    else -> {
                        _status.update { it.copy(state = MqttBridgeState.RECONNECTING, error = failure?.message) }
                        delay(wait)
                        wait = (wait * 2).coerceAtMost(MAX_RETRY_MS)
                    }
                }
            }
            Logger.i { "MQTT bridge connected" }
            session = Session(config, node, client)
            region()
            _status.update { it.copy(state = MqttBridgeState.CONNECTED, error = null) }
            kotlinx.coroutines.awaitCancellation()
        } finally {
            session = null
            stateJob.cancel()
            scope.launch(dispatchers.default) { safeCatching { client.close() } }
        }
    }

    private fun endpointOf(config: MqttBridgeConfig): MqttEndpoint {
        val broker = config.broker.trim().ifEmpty { MqttBridgeConfig.DEFAULT_BROKER }
        if (broker.contains("://")) return resolveEndpoint(broker, config.tls)
        val host = if (broker.contains(':') && !broker.startsWith("[")) "[$broker]" else broker
        return resolveEndpoint("$host:${config.port}", config.tls)
    }

    private fun ConnectionState.toBridgeState(previous: MqttBridgeState): MqttBridgeState = when (this) {
        ConnectionState.Connecting -> MqttBridgeState.CONNECTING

        ConnectionState.Connected -> MqttBridgeState.CONNECTED

        is ConnectionState.Reconnecting -> MqttBridgeState.RECONNECTING

        is ConnectionState.Disconnected ->
            if (previous == MqttBridgeState.FAILED) previous else MqttBridgeState.RECONNECTING
    }

    // endregion

    // region paths

    private suspend fun handle(event: Event) {
        when (event) {
            is Event.Packet -> {
                notePacketFlag(event.packet, event.myNodeNum)
                publishGateway(event.packet, event.myNodeNum)
                publishStandard(event.packet, event.myNodeNum)
            }

            is Event.Frame -> publishFrame(event)

            is Event.Proxy -> publishProxy(event.message)
        }
    }

    private fun config(): MqttBridgeConfig = session?.config ?: prefs.config.value

    private fun region(): String = resolveRegion(
        explicit = config().region.trim(),
        observed = observedRegion,
        loraRegion = localConfig.value.lora?.region?.takeIf { it != Config.LoRaConfig.RegionCode.UNSET }?.name,
    )
        .also { r -> if (_status.value.region != r) _status.update { it.copy(region = r) } }

    /** A packet decoded with OK to MQTT off: its encrypted proxy copy, which follows, is held back too. */
    private fun notePacketFlag(packet: MeshPacket, myNodeNum: Int) {
        if (config().ignoreOkToMqtt || packet.id == 0) return
        if (senderAllowsMqtt(packet, myNodeNum) == false) notOkPackets.note(pairKey(packet.from, packet.id), nowMillis)
    }

    private fun senderAllows(packet: MeshPacket, myNodeNum: Int): Boolean {
        if (config().ignoreOkToMqtt) return true
        val allowed =
            senderAllowsMqtt(packet, myNodeNum) ?: !notOkPackets.contains(pairKey(packet.from, packet.id), nowMillis)
        if (!allowed) count { it.copy(droppedNotOk = it.droppedNotOk + 1) }
        return allowed
    }

    @Suppress("ReturnCount")
    private suspend fun publishGateway(packet: MeshPacket, myNodeNum: Int) {
        val config = config()
        if (!config.rawUplink || packet.via_mqtt == true || !isLoraTransport(packet)) return
        if (!senderAllows(packet, myNodeNum)) return
        if (!matchesRawScope(config.rawScope, proxyIds.contains(packet.id, nowMillis))) return
        if (!gatewayIds.noteIfNew(packet.id, nowMillis)) return
        val payload = buildEnvelope(packet, myNodeNum)
        val topic = rawTopic(config.rawRootTopic, region(), packet.from)
        if (publish(topic, payload, retain = false)) count { it.copy(gateway = it.gateway + 1) }
    }

    @Suppress("ReturnCount")
    private suspend fun publishStandard(packet: MeshPacket, myNodeNum: Int) {
        val config = config()
        val nodeBroker = moduleConfig.value.mqtt?.address
        if (!standardMirrorActive(config.standardMirror, nodeBroker, config.broker)) return
        if (packet.via_mqtt == true || !isLoraTransport(packet)) return
        if (!senderAllows(packet, myNodeNum)) return
        val channel = channelName(packet.channel) ?: return
        val topic = standardTopic(config.rootTopic, region(), channel, myNodeNum) ?: return
        if (proxyIds.contains(packet.id, nowMillis)) return
        val payload = buildEnvelope(packet, myNodeNum, channel)
        if (publish(topic, payload, retain = false)) count { it.copy(standard = it.standard + 1) }
    }

    private suspend fun publishFrame(event: Event.Frame) {
        val config = config()
        val (enabled, root) =
            when (event.kind) {
                RawTunnelKind.MESHCORE -> config.jenCoreRawUplink to config.jenCoreRootTopic
                RawTunnelKind.RNODE -> config.jenRNodeRawUplink to config.jenRNodeRootTopic
                RawTunnelKind.ADSB -> config.adsbRawUplink to config.adsbRootTopic
            }
        if (!enabled || event.frame.size == 0) return
        val topic = feedTopic(root, event.kind.feedLabel(), region(), event.gatewayNum)
        if (!publish(topic, event.frame.toByteArray(), retain = false)) return
        count {
            when (event.kind) {
                RawTunnelKind.MESHCORE -> it.copy(jenCore = it.jenCore + 1)
                RawTunnelKind.RNODE -> it.copy(jenRNode = it.jenRNode + 1)
                RawTunnelKind.ADSB -> it.copy(adsb = it.adsb + 1)
            }
        }
    }

    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    private suspend fun publishProxy(message: MqttClientProxyMessage) {
        val config = config()
        val payload = message.text?.encodeToByteArray() ?: message.data_?.toByteArray() ?: return
        val envelope = decodeEnvelope(payload)
        // Muxtastic notes the id first, so the raw gateway and the mirror see it as covered.
        envelope?.packet?.id?.takeIf { it != 0 }?.let { proxyIds.note(it, nowMillis) }
        val node = session?.nodeNum
        if (!config.uplinkEnabled || node == null) {
            count { it.copy(droppedUplink = it.droppedUplink + 1) }
            return
        }
        val topic = topicUnderRoot(config.rootTopic, message.topic)
        if (!config.ignoreOkToMqtt && channelUplink(proxyChannelName(topic, envelope)) == false) {
            count { it.copy(droppedUplink = it.droppedUplink + 1) }
            return
        }
        envelope?.packet?.let { if (!senderAllows(it, node)) return }
        observedRegion(config.rootTopic, topic)?.let { observedRegion = it }
        val key = publishKey(topic, payload)
        if (recentPublishes.contains(key, nowMillis)) {
            count { it.copy(loopGuard = it.loopGuard + 1) }
            return
        }
        recentPublishes.note(key, nowMillis)
        if (publish(topic, payload, retain = message.retained == true)) count { it.copy(proxy = it.proxy + 1) }
    }

    // endregion

    private fun channelName(index: Int): String? {
        val set = channelSet.value
        val settings = set.settings.getOrNull(index) ?: return null
        val lora = set.lora_config ?: return settings.name.ifEmpty { null }
        return MeshChannel(settings, lora).name.ifEmpty { null }
    }

    /** The uplink switch of the channel called [name]; null for a channel the node does not list. */
    private fun channelUplink(name: String?): Boolean? {
        if (name == null) return null
        val set = channelSet.value
        var found: Boolean? = null
        set.settings.forEach { settings ->
            val channelName = set.lora_config?.let { MeshChannel(settings, it).name } ?: settings.name
            if (channelName == name) found = (found ?: false) || settings.uplink_enabled
        }
        return found
    }

    private suspend fun publish(topic: String, payload: ByteArray, retain: Boolean): Boolean {
        val live = session
        if (live == null || _status.value.state != MqttBridgeState.CONNECTED) {
            count { it.copy(droppedOffline = it.droppedOffline + 1) }
            return false
        }
        if (payload.size > MAX_BRIDGE_PAYLOAD) {
            Logger.w { "MQTT bridge: ${payload.size}-byte payload over $MAX_BRIDGE_PAYLOAD, dropped" }
            return false
        }
        recentPublishes.note(publishKey(topic, payload), nowMillis)
        return safeCatching {
            live.client.publish(MqttMessage(topic = topic, payload = payload, qos = QoS.AT_MOST_ONCE, retain = retain))
        }
            .onFailure { Logger.w(it) { "MQTT bridge: publish failed" } }
            .isSuccess
    }

    private inline fun count(change: (MqttBridgeStatus) -> MqttBridgeStatus) = _status.update(change)

    private fun pairKey(from: Int, id: Int): Long = (from.toLong() shl Int.SIZE_BITS) or (id.toLong() and ID_MASK)

    private fun publishKey(topic: String, payload: ByteArray): Int =
        topic.hashCode() * HASH_PRIME + payload.contentHashCode()

    private fun RawTunnelKind.feedLabel(): String = when (this) {
        RawTunnelKind.MESHCORE -> "jencore"
        RawTunnelKind.RNODE -> "jenrnode"
        RawTunnelKind.ADSB -> "adsb"
    }

    private companion object {
        const val QUEUE_CAPACITY = 512
        const val ID_WINDOW_MS = 60_000L
        const val ID_CAPACITY = 500
        const val ECHO_WINDOW_MS = 30_000L
        const val ECHO_CAPACITY = 200
        const val FIRST_RETRY_MS = 1_000L
        const val MAX_RETRY_MS = 30_000L
        const val RANDOM_ID_LENGTH = 12
        const val ID_MASK = 0xFFFFFFFFL
        const val HASH_PRIME = 31
    }
}
