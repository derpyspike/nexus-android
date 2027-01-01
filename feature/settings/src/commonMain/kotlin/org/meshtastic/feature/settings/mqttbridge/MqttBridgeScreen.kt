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
@file:Suppress("LongMethod", "TooManyFunctions")

package org.meshtastic.feature.settings.mqttbridge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.repository.MqttBridgeConfig
import org.meshtastic.core.repository.MqttBridgeMirror
import org.meshtastic.core.repository.MqttBridgeRawScope
import org.meshtastic.core.repository.MqttBridgeState
import org.meshtastic.core.repository.MqttBridgeStatus
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.discard_changes
import org.meshtastic.core.resources.mqtt_bridge
import org.meshtastic.core.resources.mqtt_bridge_adsb
import org.meshtastic.core.resources.mqtt_bridge_adsb_root
import org.meshtastic.core.resources.mqtt_bridge_broker
import org.meshtastic.core.resources.mqtt_bridge_broker_card
import org.meshtastic.core.resources.mqtt_bridge_broker_summary
import org.meshtastic.core.resources.mqtt_bridge_client_id
import org.meshtastic.core.resources.mqtt_bridge_client_name
import org.meshtastic.core.resources.mqtt_bridge_client_name_summary
import org.meshtastic.core.resources.mqtt_bridge_counts
import org.meshtastic.core.resources.mqtt_bridge_dropped
import org.meshtastic.core.resources.mqtt_bridge_enabled
import org.meshtastic.core.resources.mqtt_bridge_feed_note
import org.meshtastic.core.resources.mqtt_bridge_feeds_card
import org.meshtastic.core.resources.mqtt_bridge_ignore_ok
import org.meshtastic.core.resources.mqtt_bridge_ignore_ok_summary
import org.meshtastic.core.resources.mqtt_bridge_jencore
import org.meshtastic.core.resources.mqtt_bridge_jencore_root
import org.meshtastic.core.resources.mqtt_bridge_jenrnode
import org.meshtastic.core.resources.mqtt_bridge_jenrnode_root
import org.meshtastic.core.resources.mqtt_bridge_keepalive
import org.meshtastic.core.resources.mqtt_bridge_mirror
import org.meshtastic.core.resources.mqtt_bridge_mirror_auto
import org.meshtastic.core.resources.mqtt_bridge_mirror_off
import org.meshtastic.core.resources.mqtt_bridge_mirror_on
import org.meshtastic.core.resources.mqtt_bridge_mirror_summary
import org.meshtastic.core.resources.mqtt_bridge_note
import org.meshtastic.core.resources.mqtt_bridge_password
import org.meshtastic.core.resources.mqtt_bridge_paths_card
import org.meshtastic.core.resources.mqtt_bridge_port
import org.meshtastic.core.resources.mqtt_bridge_raw_root
import org.meshtastic.core.resources.mqtt_bridge_raw_scope
import org.meshtastic.core.resources.mqtt_bridge_raw_scope_all
import org.meshtastic.core.resources.mqtt_bridge_raw_scope_uncovered
import org.meshtastic.core.resources.mqtt_bridge_raw_uplink
import org.meshtastic.core.resources.mqtt_bridge_raw_uplink_summary
import org.meshtastic.core.resources.mqtt_bridge_region
import org.meshtastic.core.resources.mqtt_bridge_region_now
import org.meshtastic.core.resources.mqtt_bridge_region_summary
import org.meshtastic.core.resources.mqtt_bridge_root
import org.meshtastic.core.resources.mqtt_bridge_state_connected
import org.meshtastic.core.resources.mqtt_bridge_state_connecting
import org.meshtastic.core.resources.mqtt_bridge_state_failed
import org.meshtastic.core.resources.mqtt_bridge_state_off
import org.meshtastic.core.resources.mqtt_bridge_state_reconnecting
import org.meshtastic.core.resources.mqtt_bridge_state_waiting
import org.meshtastic.core.resources.mqtt_bridge_status
import org.meshtastic.core.resources.mqtt_bridge_tls
import org.meshtastic.core.resources.mqtt_bridge_topics_card
import org.meshtastic.core.resources.mqtt_bridge_uplink
import org.meshtastic.core.resources.mqtt_bridge_uplink_summary
import org.meshtastic.core.resources.mqtt_bridge_username
import org.meshtastic.core.resources.save
import org.meshtastic.core.ui.component.DropDownPreference
import org.meshtastic.core.ui.component.EditPasswordPreference
import org.meshtastic.core.ui.component.EditTextPreference
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.component.SwitchPreference
import org.meshtastic.core.ui.component.TitledCard

/** Settings and live counters of the phone's own Muxtastic-style MQTT bridge. Nothing changes until Save. */
@Composable
fun MqttBridgeScreen(viewModel: MqttBridgeViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val saved by viewModel.config.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    var draft by remember(saved) { mutableStateOf(saved) }
    val valid =
        listOf(draft.rootTopic, draft.rawRootTopic, draft.region, draft.jenCoreRootTopic, draft.jenRNodeRootTopic)
            .plus(draft.adsbRootTopic)
            .all(::topicPartValid)
    val changed = draft != saved

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.mqtt_bridge),
                canNavigateUp = true,
                onNavigateUp = onBack,
                ourNode = null,
                showNodeChip = false,
                onClickChip = {},
                actions = {
                    if (changed) {
                        TextButton(onClick = { draft = saved }) { Text(stringResource(Res.string.discard_changes)) }
                        TextButton(onClick = { viewModel.save(draft) }, enabled = valid) {
                            Text(stringResource(Res.string.save))
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { StatusCard(saved, status) }
            item {
                TitledCard(title = null) {
                    Text(
                        stringResource(Res.string.mqtt_bridge_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.mqtt_bridge_enabled),
                        checked = draft.enabled,
                        enabled = true,
                        onCheckedChange = { draft = draft.copy(enabled = it) },
                        containerColor = CardDefaults.cardColors().containerColor,
                    )
                }
            }
            item { BrokerCard(draft, onChange = { draft = it }) }
            item { TopicsCard(draft, onChange = { draft = it }) }
            item { PathsCard(draft, onChange = { draft = it }) }
            item { FeedsCard(draft, onChange = { draft = it }) }
        }
    }
}

@Composable
private fun StatusCard(config: MqttBridgeConfig, status: MqttBridgeStatus, modifier: Modifier = Modifier) {
    val failed = status.state == MqttBridgeState.FAILED
    Card(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(Res.string.mqtt_bridge_status), style = MaterialTheme.typography.titleMedium)
            Text(
                text = status.state.label() + status.error?.let { " · $it" }.orEmpty(),
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (config.enabled) {
                status.clientId?.let { Detail(stringResource(Res.string.mqtt_bridge_client_id, it)) }
                status.region?.let { Detail(stringResource(Res.string.mqtt_bridge_region_now, it)) }
                Detail(
                    stringResource(
                        Res.string.mqtt_bridge_counts,
                        status.published,
                        status.proxy,
                        status.gateway,
                        status.standard,
                        status.jenCore,
                        status.jenRNode,
                        status.adsb,
                    ),
                )
                Detail(
                    stringResource(
                        Res.string.mqtt_bridge_dropped,
                        status.droppedNotOk,
                        status.droppedUplink,
                        status.droppedOffline,
                        status.loopGuard,
                    ),
                )
            }
        }
    }
}

@Composable
private fun Detail(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MqttBridgeState.label(): String = stringResource(
    when (this) {
        MqttBridgeState.OFF -> Res.string.mqtt_bridge_state_off
        MqttBridgeState.WAITING_FOR_NODE -> Res.string.mqtt_bridge_state_waiting
        MqttBridgeState.CONNECTING -> Res.string.mqtt_bridge_state_connecting
        MqttBridgeState.CONNECTED -> Res.string.mqtt_bridge_state_connected
        MqttBridgeState.RECONNECTING -> Res.string.mqtt_bridge_state_reconnecting
        MqttBridgeState.FAILED -> Res.string.mqtt_bridge_state_failed
    },
)

@Composable
private fun BrokerCard(draft: MqttBridgeConfig, onChange: (MqttBridgeConfig) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    val done = KeyboardActions(onDone = { focus.clearFocus() })
    TitledCard(title = stringResource(Res.string.mqtt_bridge_broker_card), modifier = modifier) {
        BridgeTextField(
            title = stringResource(Res.string.mqtt_bridge_broker),
            summary = stringResource(Res.string.mqtt_bridge_broker_summary),
            value = draft.broker,
            keyboardType = KeyboardType.Uri,
            onValueChange = { onChange(draft.copy(broker = it)) },
        )
        EditTextPreference(
            title = stringResource(Res.string.mqtt_bridge_port),
            value = draft.port,
            enabled = true,
            keyboardActions = done,
            onValueChanged = { onChange(draft.copy(port = it)) },
        )
        SwitchPreference(
            title = stringResource(Res.string.mqtt_bridge_tls),
            checked = draft.tls,
            enabled = true,
            onCheckedChange = { tls ->
                // Follow the port along when it is still the other mode's default.
                val port =
                    when {
                        tls && draft.port == MqttBridgeConfig.DEFAULT_PLAIN_PORT -> MqttBridgeConfig.DEFAULT_TLS_PORT
                        !tls && draft.port == MqttBridgeConfig.DEFAULT_TLS_PORT -> MqttBridgeConfig.DEFAULT_PLAIN_PORT
                        else -> draft.port
                    }
                onChange(draft.copy(tls = tls, port = port))
            },
            containerColor = CardDefaults.cardColors().containerColor,
        )
        BridgeTextField(
            stringResource(Res.string.mqtt_bridge_username),
            value = draft.username,
            onValueChange = {
                onChange(draft.copy(username = it))
            },
        )
        EditPasswordPreference(
            title = stringResource(Res.string.mqtt_bridge_password),
            value = draft.password,
            maxSize = 0,
            enabled = true,
            keyboardActions = done,
            onValueChanged = { onChange(draft.copy(password = it)) },
        )
        BridgeTextField(
            title = stringResource(Res.string.mqtt_bridge_client_name),
            summary = stringResource(Res.string.mqtt_bridge_client_name_summary),
            value = draft.clientName,
            onValueChange = { onChange(draft.copy(clientName = it)) },
        )
        EditTextPreference(
            title = stringResource(Res.string.mqtt_bridge_keepalive),
            value = draft.keepaliveSeconds,
            enabled = true,
            keyboardActions = done,
            onValueChanged = { onChange(draft.copy(keepaliveSeconds = it)) },
        )
    }
}

@Composable
private fun TopicsCard(draft: MqttBridgeConfig, onChange: (MqttBridgeConfig) -> Unit, modifier: Modifier = Modifier) {
    TitledCard(title = stringResource(Res.string.mqtt_bridge_topics_card), modifier = modifier) {
        BridgeTextField(
            stringResource(Res.string.mqtt_bridge_root),
            value = draft.rootTopic,
            topic = true,
            onValueChange = {
                onChange(draft.copy(rootTopic = it))
            },
        )
        BridgeTextField(
            stringResource(Res.string.mqtt_bridge_raw_root),
            value = draft.rawRootTopic,
            topic = true,
            onValueChange = {
                onChange(draft.copy(rawRootTopic = it))
            },
        )
        BridgeTextField(
            title = stringResource(Res.string.mqtt_bridge_region),
            summary = stringResource(Res.string.mqtt_bridge_region_summary),
            value = draft.region,
            topic = true,
            onValueChange = { onChange(draft.copy(region = it)) },
        )
    }
}

@Composable
private fun PathsCard(draft: MqttBridgeConfig, onChange: (MqttBridgeConfig) -> Unit, modifier: Modifier = Modifier) {
    val container = CardDefaults.cardColors().containerColor
    TitledCard(title = stringResource(Res.string.mqtt_bridge_paths_card), modifier = modifier) {
        SwitchPreference(
            title = stringResource(Res.string.mqtt_bridge_uplink),
            summary = stringResource(Res.string.mqtt_bridge_uplink_summary),
            checked = draft.uplinkEnabled,
            enabled = true,
            onCheckedChange = { onChange(draft.copy(uplinkEnabled = it)) },
            containerColor = container,
        )
        SwitchPreference(
            title = stringResource(Res.string.mqtt_bridge_raw_uplink),
            summary = stringResource(Res.string.mqtt_bridge_raw_uplink_summary),
            checked = draft.rawUplink,
            enabled = true,
            onCheckedChange = { onChange(draft.copy(rawUplink = it)) },
            containerColor = container,
        )
        DropDownPreference(
            title = stringResource(Res.string.mqtt_bridge_raw_scope),
            enabled = draft.rawUplink,
            items =
            listOf(
                MqttBridgeRawScope.UNCOVERED to stringResource(Res.string.mqtt_bridge_raw_scope_uncovered),
                MqttBridgeRawScope.ALL to stringResource(Res.string.mqtt_bridge_raw_scope_all),
            ),
            selectedItem = draft.rawScope,
            onItemSelected = { onChange(draft.copy(rawScope = it)) },
        )
        DropDownPreference(
            title = stringResource(Res.string.mqtt_bridge_mirror),
            summary = stringResource(Res.string.mqtt_bridge_mirror_summary),
            enabled = true,
            items =
            listOf(
                MqttBridgeMirror.AUTO to stringResource(Res.string.mqtt_bridge_mirror_auto),
                MqttBridgeMirror.ON to stringResource(Res.string.mqtt_bridge_mirror_on),
                MqttBridgeMirror.OFF to stringResource(Res.string.mqtt_bridge_mirror_off),
            ),
            selectedItem = draft.standardMirror,
            onItemSelected = { onChange(draft.copy(standardMirror = it)) },
        )
        SwitchPreference(
            title = stringResource(Res.string.mqtt_bridge_ignore_ok),
            summary = stringResource(Res.string.mqtt_bridge_ignore_ok_summary),
            checked = draft.ignoreOkToMqtt,
            enabled = true,
            onCheckedChange = { onChange(draft.copy(ignoreOkToMqtt = it)) },
            containerColor = container,
        )
    }
}

@Composable
private fun FeedsCard(draft: MqttBridgeConfig, onChange: (MqttBridgeConfig) -> Unit, modifier: Modifier = Modifier) {
    val container = CardDefaults.cardColors().containerColor
    TitledCard(title = stringResource(Res.string.mqtt_bridge_feeds_card), modifier = modifier) {
        Text(
            stringResource(Res.string.mqtt_bridge_feed_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        SwitchPreference(
            title = stringResource(Res.string.mqtt_bridge_jencore),
            checked = draft.jenCoreRawUplink,
            enabled = true,
            onCheckedChange = { onChange(draft.copy(jenCoreRawUplink = it)) },
            containerColor = container,
        )
        BridgeTextField(
            stringResource(Res.string.mqtt_bridge_jencore_root),
            value = draft.jenCoreRootTopic,
            topic = true,
            onValueChange = {
                onChange(draft.copy(jenCoreRootTopic = it))
            },
        )
        SwitchPreference(
            title = stringResource(Res.string.mqtt_bridge_jenrnode),
            checked = draft.jenRNodeRawUplink,
            enabled = true,
            onCheckedChange = { onChange(draft.copy(jenRNodeRawUplink = it)) },
            containerColor = container,
        )
        BridgeTextField(
            stringResource(Res.string.mqtt_bridge_jenrnode_root),
            value = draft.jenRNodeRootTopic,
            topic = true,
            onValueChange = {
                onChange(draft.copy(jenRNodeRootTopic = it))
            },
        )
        SwitchPreference(
            title = stringResource(Res.string.mqtt_bridge_adsb),
            checked = draft.adsbRawUplink,
            enabled = true,
            onCheckedChange = { onChange(draft.copy(adsbRawUplink = it)) },
            containerColor = container,
        )
        BridgeTextField(
            stringResource(Res.string.mqtt_bridge_adsb_root),
            value = draft.adsbRootTopic,
            topic = true,
            onValueChange = {
                onChange(draft.copy(adsbRootTopic = it))
            },
        )
    }
}

/** A one-line text setting; a [topic] part is marked wrong while it holds `+` or `#`. */
@Composable
private fun BridgeTextField(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    topic: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val focus = LocalFocusManager.current
    EditTextPreference(
        title = title,
        value = value,
        summary = summary,
        enabled = true,
        isError = topic && !topicPartValid(value),
        keyboardOptions = KeyboardOptions.Default.copy(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        onValueChanged = onValueChange,
        modifier = modifier,
    )
}
