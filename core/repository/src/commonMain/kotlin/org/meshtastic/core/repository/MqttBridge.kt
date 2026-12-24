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
package org.meshtastic.core.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.ByteString
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.MqttClientProxyMessage

/** Which packets the raw gateway publishes: everything, or only what the node's own MQTT proxy did not. */
enum class MqttBridgeRawScope {
    UNCOVERED,
    ALL,
}

/** The standard `msh/…/2/e/…` mirror: [AUTO] only when the node's own broker is a different one. */
enum class MqttBridgeMirror {
    AUTO,
    ON,
    OFF,
}

/**
 * The phone's own MQTT bridge, with the same feeds and topics as Muxtastic's `[mqtt_bridge]` so a Muxtastic web UI (or
 * anything else that reads them) can take the phone as one more gateway. It connects to its own broker, separate from
 * the node's MQTT module and the client proxy. The field names follow Muxtastic's config keys.
 */
data class MqttBridgeConfig(
    val enabled: Boolean = false,
    val broker: String = DEFAULT_BROKER,
    val port: Int = DEFAULT_TLS_PORT,
    val tls: Boolean = true,
    val username: String = "",
    val password: String = "",
    /** Muxtastic's `mqtt_username`: gives a stable client id. Empty gives a new id each connection. */
    val clientName: String = "",
    /** Relays the node's MQTT client proxy messages (topic and payload as they are). */
    val uplinkEnabled: Boolean = true,
    /** Publishes regardless of the channel's uplink switch and the sender's OK to MQTT bit. */
    val ignoreOkToMqtt: Boolean = false,
    val rootTopic: String = "msh",
    val rawRootTopic: String = "raw",
    /** Empty: the region in the node's proxy topics, then the node's LoRa region, then `EU_868`. */
    val region: String = "",
    val rawUplink: Boolean = false,
    val rawScope: MqttBridgeRawScope = MqttBridgeRawScope.UNCOVERED,
    val standardMirror: MqttBridgeMirror = MqttBridgeMirror.AUTO,
    val jenCoreRawUplink: Boolean = false,
    val jenRNodeRawUplink: Boolean = false,
    val adsbRawUplink: Boolean = false,
    val jenCoreRootTopic: String = "jencore",
    val jenRNodeRootTopic: String = "jenrnode",
    val adsbRootTopic: String = "adsb",
    val keepaliveSeconds: Int = DEFAULT_KEEPALIVE,
) {
    companion object {
        const val DEFAULT_BROKER = "mqtt.meshtastic.org"
        const val DEFAULT_TLS_PORT = 8883
        const val DEFAULT_PLAIN_PORT = 1883
        const val DEFAULT_KEEPALIVE = 60
    }
}

/** The saved [MqttBridgeConfig]. The password is kept apart from the other settings and never goes into a backup. */
interface MqttBridgePrefs {
    val config: StateFlow<MqttBridgeConfig>

    fun setConfig(config: MqttBridgeConfig)
}

enum class MqttBridgeState {
    OFF,

    /** Enabled, but no radio has told the app its node number yet; the bridge never publishes with a made-up id. */
    WAITING_FOR_NODE,
    CONNECTING,
    CONNECTED,
    RECONNECTING,

    /** The broker refused the login or the address can't be opened here; retrying will not help. */
    FAILED,
}

/** What the bridge has done since it was last switched on, as Muxtastic's "MQTT bridge stats" line counts it. */
data class MqttBridgeStatus(
    val state: MqttBridgeState = MqttBridgeState.OFF,
    val clientId: String? = null,
    val region: String? = null,
    val error: String? = null,
    val proxy: Long = 0,
    val gateway: Long = 0,
    val standard: Long = 0,
    val jenCore: Long = 0,
    val jenRNode: Long = 0,
    val adsb: Long = 0,
    val droppedNotOk: Long = 0,
    val droppedUplink: Long = 0,
    val droppedOffline: Long = 0,
    val loopGuard: Long = 0,
) {
    val published: Long
        get() = proxy + gateway + standard + jenCore + jenRNode + adsb
}

/** Takes what the radio delivers and publishes it on the bridge's broker. Every call returns at once. */
interface MqttBridge {
    val status: StateFlow<MqttBridgeStatus>

    /** A mesh packet from the connected radio (decoded or not, but not a JRAW tunnel chunk). */
    fun onMeshPacket(packet: MeshPacket, myNodeNum: Int)

    /** A reassembled JRAW tunnel frame; the connected radio, [gatewayNum], heard it. */
    fun onRawTunnelFrame(kind: RawTunnelKind, frame: ByteString, gatewayNum: Int)

    /** An MQTT client proxy message the radio wants published. */
    fun onProxyMessage(message: MqttClientProxyMessage)
}

/** A bridge that does nothing, for tests and for places without one. */
object NoopMqttBridge : MqttBridge {
    private val idle = MutableStateFlow(MqttBridgeStatus())
    override val status: StateFlow<MqttBridgeStatus> = idle.asStateFlow()

    override fun onMeshPacket(packet: MeshPacket, myNodeNum: Int) = Unit

    override fun onRawTunnelFrame(kind: RawTunnelKind, frame: ByteString, gatewayNum: Int) = Unit

    override fun onProxyMessage(message: MqttClientProxyMessage) = Unit
}
