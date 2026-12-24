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
package org.meshtastic.core.prefs.mqtt

import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.Single
import org.meshtastic.core.common.di.ApplicationCoroutineScope
import org.meshtastic.core.prefs.di.RadioDataStore
import org.meshtastic.core.prefs.di.UiDataStore
import org.meshtastic.core.prefs.store.PrefsSnapshot
import org.meshtastic.core.prefs.store.booleanPrefsKey
import org.meshtastic.core.prefs.store.intPrefsKey
import org.meshtastic.core.prefs.store.stringPrefsKey
import org.meshtastic.core.repository.MqttBridgeConfig
import org.meshtastic.core.repository.MqttBridgeMirror
import org.meshtastic.core.repository.MqttBridgePrefs
import org.meshtastic.core.repository.MqttBridgeRawScope

/**
 * The bridge settings live in the UI store with the other app settings. The password alone lives in the radio store,
 * which the settings backup leaves out, so an exported settings file never carries it.
 */
@Single
class MqttBridgePrefsImpl(
    private val settings: UiDataStore,
    private val secrets: RadioDataStore,
    private val scope: ApplicationCoroutineScope,
) : MqttBridgePrefs {

    override val config: StateFlow<MqttBridgeConfig> =
        combine(settings.data, secrets.data) { values, secret ->
            values.toConfig().copy(password = secret[PASSWORD].orEmpty())
        }
            .stateIn(scope, SharingStarted.Eagerly, MqttBridgeConfig())

    override fun setConfig(config: MqttBridgeConfig) {
        scope.launch {
            settings.edit { e ->
                e[ENABLED] = config.enabled
                e[BROKER] = config.broker
                e[PORT] = config.port
                e[TLS] = config.tls
                e[USERNAME] = config.username
                e[CLIENT_NAME] = config.clientName
                e[UPLINK] = config.uplinkEnabled
                e[IGNORE_OK] = config.ignoreOkToMqtt
                e[ROOT] = config.rootTopic
                e[RAW_ROOT] = config.rawRootTopic
                e[REGION] = config.region
                e[RAW_UPLINK] = config.rawUplink
                e[RAW_SCOPE] = config.rawScope.name
                e[MIRROR] = config.standardMirror.name
                e[JENCORE] = config.jenCoreRawUplink
                e[JENRNODE] = config.jenRNodeRawUplink
                e[ADSB] = config.adsbRawUplink
                e[JENCORE_ROOT] = config.jenCoreRootTopic
                e[JENRNODE_ROOT] = config.jenRNodeRootTopic
                e[ADSB_ROOT] = config.adsbRootTopic
                e[KEEPALIVE] = config.keepaliveSeconds
            }
            secrets.edit { e -> e[PASSWORD] = config.password }
        }
    }

    private fun PrefsSnapshot.toConfig(): MqttBridgeConfig {
        val d = MqttBridgeConfig()
        return MqttBridgeConfig(
            enabled = this[ENABLED] ?: d.enabled,
            broker = this[BROKER] ?: d.broker,
            port = this[PORT] ?: d.port,
            tls = this[TLS] ?: d.tls,
            username = this[USERNAME] ?: d.username,
            clientName = this[CLIENT_NAME] ?: d.clientName,
            uplinkEnabled = this[UPLINK] ?: d.uplinkEnabled,
            ignoreOkToMqtt = this[IGNORE_OK] ?: d.ignoreOkToMqtt,
            rootTopic = this[ROOT] ?: d.rootTopic,
            rawRootTopic = this[RAW_ROOT] ?: d.rawRootTopic,
            region = this[REGION] ?: d.region,
            rawUplink = this[RAW_UPLINK] ?: d.rawUplink,
            rawScope = MqttBridgeRawScope.entries.firstOrNull { it.name == this[RAW_SCOPE] } ?: d.rawScope,
            standardMirror = MqttBridgeMirror.entries.firstOrNull { it.name == this[MIRROR] } ?: d.standardMirror,
            jenCoreRawUplink = this[JENCORE] ?: d.jenCoreRawUplink,
            jenRNodeRawUplink = this[JENRNODE] ?: d.jenRNodeRawUplink,
            adsbRawUplink = this[ADSB] ?: d.adsbRawUplink,
            jenCoreRootTopic = this[JENCORE_ROOT] ?: d.jenCoreRootTopic,
            jenRNodeRootTopic = this[JENRNODE_ROOT] ?: d.jenRNodeRootTopic,
            adsbRootTopic = this[ADSB_ROOT] ?: d.adsbRootTopic,
            keepaliveSeconds = this[KEEPALIVE] ?: d.keepaliveSeconds,
        )
    }

    private companion object {
        val ENABLED = booleanPrefsKey("mqtt_bridge_enabled")
        val BROKER = stringPrefsKey("mqtt_bridge_broker")
        val PORT = intPrefsKey("mqtt_bridge_port")
        val TLS = booleanPrefsKey("mqtt_bridge_tls")
        val USERNAME = stringPrefsKey("mqtt_bridge_username")
        val PASSWORD = stringPrefsKey("mqtt_bridge_password")
        val CLIENT_NAME = stringPrefsKey("mqtt_bridge_client_name")
        val UPLINK = booleanPrefsKey("mqtt_bridge_uplink")
        val IGNORE_OK = booleanPrefsKey("mqtt_bridge_ignore_ok_to_mqtt")
        val ROOT = stringPrefsKey("mqtt_bridge_root_topic")
        val RAW_ROOT = stringPrefsKey("mqtt_bridge_raw_root_topic")
        val REGION = stringPrefsKey("mqtt_bridge_region")
        val RAW_UPLINK = booleanPrefsKey("mqtt_bridge_raw_uplink")
        val RAW_SCOPE = stringPrefsKey("mqtt_bridge_raw_scope")
        val MIRROR = stringPrefsKey("mqtt_bridge_standard_mirror")
        val JENCORE = booleanPrefsKey("mqtt_bridge_jencore_raw_uplink")
        val JENRNODE = booleanPrefsKey("mqtt_bridge_jenrnode_raw_uplink")
        val ADSB = booleanPrefsKey("mqtt_bridge_adsb_raw_uplink")
        val JENCORE_ROOT = stringPrefsKey("mqtt_bridge_jencore_root_topic")
        val JENRNODE_ROOT = stringPrefsKey("mqtt_bridge_jenrnode_root_topic")
        val ADSB_ROOT = stringPrefsKey("mqtt_bridge_adsb_root_topic")
        val KEEPALIVE = intPrefsKey("mqtt_bridge_keepalive")
    }
}
