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
@file:Suppress("TooManyFunctions", "ReturnCount")

package org.meshtastic.core.data.mqttbridge

import org.meshtastic.core.model.util.decodeOrNull
import org.meshtastic.core.repository.MqttBridgeConfig
import org.meshtastic.core.repository.MqttBridgeMirror
import org.meshtastic.core.repository.MqttBridgeRawScope
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.ServiceEnvelope

// The rules of Muxtastic's MQTT bridge (muxtastic-core/src/mqtt.rs and muxtastic/src/mqtt.rs), one function each, so
// the phone publishes exactly what a Muxtastic in its place would.

/** Brokers drop anything bigger; Muxtastic's `MAX_PAYLOAD`. */
internal const val MAX_BRIDGE_PAYLOAD = 512
internal const val DEFAULT_BRIDGE_REGION = "EU_868"
private const val CLIENT_ID_MAX = 32
private const val FALLBACK_CLIENT_ID = "jentastic"
private const val LORA_TRANSPORT_FIRST = 1
private const val LORA_TRANSPORT_LAST = 4
private const val OK_TO_MQTT_BIT = 1

/** Printable ASCII only, at most 32 characters (the MQTT 3.1 limit). */
internal fun sanitizeClientId(raw: String): String =
    raw.filter { it in '!'..'~' }.take(CLIENT_ID_MAX).ifEmpty { FALLBACK_CLIENT_ID }

/**
 * `jen-v{version}-{name}-{nodehex}` with a [name], or `jen-v{version}-{nodehex}-{random12}` without one (a new id per
 * connection). The name is cut so the node id always fits. Muxtastic's own ids start `mux-v`.
 */
internal fun bridgeClientId(version: String, name: String, nodeNum: Int, random12: String): String {
    val prefix = "jen-v$version-"
    val node = nodeHex(nodeNum)
    val raw =
        if (name.isEmpty()) {
            "$prefix$node-$random12"
        } else {
            val budget = (CLIENT_ID_MAX - prefix.length - 1 - node.length).coerceAtLeast(0)
            "$prefix${name.filter { it in '!'..'~' }.take(budget)}-$node"
        }
    return sanitizeClientId(raw)
}

internal fun nodeHex(nodeNum: Int): String = nodeNum.toUInt().toString(HEX).padStart(NODE_HEX_DIGITS, '0')

internal fun gatewayId(nodeNum: Int): String = "!" + nodeHex(nodeNum)

/** The bare lowercase host: no scheme, path or port, IPv6 without brackets; empty means the public broker. */
internal fun normalizeBrokerHost(address: String): String {
    var rest = address.trim().lowercase()
    for (scheme in listOf("mqtt://", "mqtts://", "tcp://", "ssl://")) {
        if (rest.startsWith(scheme)) {
            rest = rest.removePrefix(scheme)
            break
        }
    }
    val authority = rest.substringBefore('/')
    if (authority.isEmpty()) return rest.ifEmpty { MqttBridgeConfig.DEFAULT_BROKER }
    if (authority.startsWith("[")) {
        val host = authority.removePrefix("[").substringBefore(']', missingDelimiterValue = "")
        return host.ifEmpty { authority }
    }
    val colons = authority.count { it == ':' }
    return when {
        colons == 0 -> authority
        colons == 1 && authority.substringBefore(':').isNotEmpty() -> authority.substringBefore(':')
        else -> authority // a bare IPv6 address, or something that is not a host:port
    }
}

/** [topic] as it is when already under [root], otherwise moved under it. */
internal fun topicUnderRoot(root: String, topic: String): String {
    val r = root.trimEnd('/')
    return if (topic == r || topic.startsWith("$r/")) topic else "$r/${topic.trimStart('/')}"
}

/** The region in a `{root}/{region}/…` proxy topic. */
internal fun observedRegion(root: String, topic: String): String? {
    val parts = topic.split('/')
    if (parts.size < 2 || parts[0] != root.trimEnd('/')) return null
    return parts[1].ifEmpty { null }
}

/** The configured region, else the one the node's proxy topics use, else the node's LoRa region, else `EU_868`. */
internal fun resolveRegion(explicit: String, observed: String?, loraRegion: String?): String =
    explicit.ifEmpty { null } ?: observed?.ifEmpty { null } ?: loraRegion?.ifEmpty { null } ?: DEFAULT_BRIDGE_REGION

/** `raw/{region}/!{sender}`: the raw gateway. */
internal fun rawTopic(rawRoot: String, region: String, sender: Int): String =
    "${rawRoot.trimEnd('/')}/$region/${gatewayId(sender)}"

/** `msh/{region}/2/e/{channel}/!{gateway}`: the standard mirror, as the firmware names it. */
internal fun standardTopic(root: String, region: String, channel: String, gatewayNum: Int): String? =
    if (channel.isEmpty()) null else "${root.trimEnd('/')}/$region/2/e/$channel/${gatewayId(gatewayNum)}"

/** `jencore/{region}/!{gateway}` and the like: one JRAW feed. An empty root falls back to [label]. */
internal fun feedTopic(root: String, label: String, region: String, gatewayNum: Int): String =
    "${root.trim().ifEmpty { label }.trimEnd('/')}/$region/${gatewayId(gatewayNum)}"

/** Only packets that came over LoRa (transport 1 to 4) are gatewayed or mirrored. */
internal fun isLoraTransport(packet: MeshPacket): Boolean =
    packet.transport_mechanism.value in LORA_TRANSPORT_FIRST..LORA_TRANSPORT_LAST

/**
 * Whether the sender lets gateways put [packet] on MQTT, as the firmware decides in `MQTT::onSend`: bit 0 of the
 * decoded bitfield, where no bitfield means no. The connected node's own packets always may. Null for an encrypted
 * packet, whose bit is inside the ciphertext.
 */
internal fun senderAllowsMqtt(packet: MeshPacket, myNodeNum: Int): Boolean? {
    if (packet.from == 0 || packet.from == myNodeNum) return true
    val decoded = packet.decoded ?: return null
    return ((decoded.bitfield ?: 0) and OK_TO_MQTT_BIT) != 0
}

internal fun matchesRawScope(scope: MqttBridgeRawScope, proxyPublished: Boolean): Boolean = when (scope) {
    MqttBridgeRawScope.ALL -> true
    MqttBridgeRawScope.UNCOVERED -> !proxyPublished
}

/** [MqttBridgeMirror.AUTO] mirrors only when the node's own broker is not the bridge's. */
internal fun standardMirrorActive(mode: MqttBridgeMirror, nodeBroker: String?, bridgeBroker: String): Boolean =
    when (mode) {
        MqttBridgeMirror.ON -> true
        MqttBridgeMirror.OFF -> false
        MqttBridgeMirror.AUTO -> normalizeBrokerHost(nodeBroker.orEmpty()) != normalizeBrokerHost(bridgeBroker)
    }

internal fun buildEnvelope(packet: MeshPacket, gatewayNum: Int, channelId: String = ""): ByteArray =
    ServiceEnvelope.Builder()
        .also { wb ->
            wb.packet = packet
            wb.channel_id = channelId
            wb.gateway_id = gatewayId(gatewayNum)
        }
        .build()
        .encode()

internal fun decodeEnvelope(payload: ByteArray): ServiceEnvelope? = ServiceEnvelope.ADAPTER.decodeOrNull(payload)

/**
 * The channel a proxy message belongs to: the envelope's `channel_id`, else the name after `/2/e/`, `/2/c/` or
 * `/2/json/`.
 */
internal fun proxyChannelName(topic: String, envelope: ServiceEnvelope?): String? {
    if (envelope?.packet != null && envelope.channel_id.isNotEmpty()) return envelope.channel_id
    val parts = topic.split('/')
    val at = parts.indexOf("2")
    if (at < 0 || at + 2 >= parts.size) return null
    if (parts[at + 1] !in setOf("e", "c", "json")) return null
    return parts[at + 2].takeIf { it.isNotEmpty() && !it.startsWith('!') }
}

/** Ids (or any keys) seen within the last [windowMs], at most [capacity] of them, oldest dropped first. */
internal class RecentKeys<K>(private val windowMs: Long, private val capacity: Int) {
    private val seen = LinkedHashMap<K, Long>()

    fun contains(key: K, nowMs: Long): Boolean {
        dropExpired(nowMs)
        return key in seen
    }

    fun note(key: K, nowMs: Long) {
        dropExpired(nowMs)
        seen.remove(key)
        seen[key] = nowMs
        while (seen.size > capacity) seen.remove(seen.keys.first())
    }

    /** Notes [key] and says whether it was new. */
    fun noteIfNew(key: K, nowMs: Long): Boolean {
        if (contains(key, nowMs)) return false
        note(key, nowMs)
        return true
    }

    private fun dropExpired(nowMs: Long) {
        val it = seen.entries.iterator()
        while (it.hasNext()) {
            if (nowMs - it.next().value > windowMs) it.remove() else break
        }
    }
}

private const val HEX = 16
private const val NODE_HEX_DIGITS = 8
