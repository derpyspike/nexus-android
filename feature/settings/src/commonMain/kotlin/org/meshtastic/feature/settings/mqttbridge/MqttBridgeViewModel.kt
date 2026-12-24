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
package org.meshtastic.feature.settings.mqttbridge

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.repository.MqttBridge
import org.meshtastic.core.repository.MqttBridgeConfig
import org.meshtastic.core.repository.MqttBridgePrefs
import org.meshtastic.core.repository.MqttBridgeStatus

@KoinViewModel
class MqttBridgeViewModel(private val prefs: MqttBridgePrefs, bridge: MqttBridge) : ViewModel() {
    val config: StateFlow<MqttBridgeConfig> = prefs.config
    val status: StateFlow<MqttBridgeStatus> = bridge.status

    fun save(config: MqttBridgeConfig) = prefs.setConfig(config.normalized())
}

/** Trims what was typed and puts back the default for a topic root left empty, so no topic starts with `/`. */
internal fun MqttBridgeConfig.normalized(): MqttBridgeConfig {
    val d = MqttBridgeConfig()
    fun root(value: String, default: String) = value.trim().trim('/').ifEmpty { default }
    return copy(
        broker = broker.trim(),
        username = username.trim(),
        clientName = clientName.trim(),
        rootTopic = root(rootTopic, d.rootTopic),
        rawRootTopic = root(rawRootTopic, d.rawRootTopic),
        region = region.trim().trim('/'),
        jenCoreRootTopic = root(jenCoreRootTopic, d.jenCoreRootTopic),
        jenRNodeRootTopic = root(jenRNodeRootTopic, d.jenRNodeRootTopic),
        adsbRootTopic = root(adsbRootTopic, d.adsbRootTopic),
        port = port.takeIf { it in 1..MAX_PORT } ?: if (tls) d.port else MqttBridgeConfig.DEFAULT_PLAIN_PORT,
        keepaliveSeconds = keepaliveSeconds.coerceIn(MIN_KEEPALIVE, MAX_KEEPALIVE),
    )
}

/** A topic root or region may not hold MQTT wildcards. */
internal fun topicPartValid(value: String): Boolean = value.none { it == '+' || it == '#' }

private const val MAX_PORT = 65535
private const val MIN_KEEPALIVE = 10
private const val MAX_KEEPALIVE = 3600
