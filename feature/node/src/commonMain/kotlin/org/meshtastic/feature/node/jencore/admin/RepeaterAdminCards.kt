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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.MeshCoreRepeaterStatus
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.meshcore_admin_airtime
import org.meshtastic.core.resources.meshcore_admin_battery
import org.meshtastic.core.resources.meshcore_admin_direct
import org.meshtastic.core.resources.meshcore_admin_duplicates
import org.meshtastic.core.resources.meshcore_admin_error_flags
import org.meshtastic.core.resources.meshcore_admin_errors
import org.meshtastic.core.resources.meshcore_admin_firmware_level
import org.meshtastic.core.resources.meshcore_admin_flood
import org.meshtastic.core.resources.meshcore_admin_last_signal
import org.meshtastic.core.resources.meshcore_admin_logged_in
import org.meshtastic.core.resources.meshcore_admin_login
import org.meshtastic.core.resources.meshcore_admin_no_answer
import org.meshtastic.core.resources.meshcore_admin_no_answer_login
import org.meshtastic.core.resources.meshcore_admin_node_clock
import org.meshtastic.core.resources.meshcore_admin_noise
import org.meshtastic.core.resources.meshcore_admin_packets
import org.meshtastic.core.resources.meshcore_admin_password
import org.meshtastic.core.resources.meshcore_admin_password_hint
import org.meshtastic.core.resources.meshcore_admin_queue
import org.meshtastic.core.resources.meshcore_admin_role_admin
import org.meshtastic.core.resources.meshcore_admin_role_guest
import org.meshtastic.core.resources.meshcore_admin_role_read_only
import org.meshtastic.core.resources.meshcore_admin_role_read_write
import org.meshtastic.core.resources.meshcore_admin_route_direct
import org.meshtastic.core.resources.meshcore_admin_route_flood
import org.meshtastic.core.resources.meshcore_admin_status
import org.meshtastic.core.resources.meshcore_admin_status_at
import org.meshtastic.core.resources.meshcore_admin_status_refresh
import org.meshtastic.core.resources.meshcore_admin_trust_confirm
import org.meshtastic.core.resources.meshcore_admin_trust_text
import org.meshtastic.core.resources.meshcore_admin_trust_title
import org.meshtastic.core.resources.meshcore_admin_uptime
import org.meshtastic.core.resources.meshcore_admin_waiting
import org.meshtastic.feature.node.jencore.formatClockOffset

private const val MILLIS_PER_SECOND = 1000L
private const val KEY_GROUP_CHARS = 8
private const val MILLIVOLTS_PER_VOLT = 1000.0

@Composable
internal fun TrustCard(keyHex: String, onTrust: () -> Unit) {
    AdminCard {
        Text(text = stringResource(Res.string.meshcore_admin_trust_title), style = MaterialTheme.typography.titleMedium)
        Note(stringResource(Res.string.meshcore_admin_trust_text))
        SelectionContainer {
            Text(
                text = keyHex.chunked(KEY_GROUP_CHARS).joinToString(" "),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
        Button(onClick = onTrust) { Text(stringResource(Res.string.meshcore_admin_trust_confirm)) }
    }
}

@Composable
private fun roleLabel(role: AdminRole): String = when (role) {
    AdminRole.GUEST -> stringResource(Res.string.meshcore_admin_role_guest)
    AdminRole.READ_ONLY -> stringResource(Res.string.meshcore_admin_role_read_only)
    AdminRole.READ_WRITE -> stringResource(Res.string.meshcore_admin_role_read_write)
    AdminRole.ADMIN -> stringResource(Res.string.meshcore_admin_role_admin)
}

@Composable
internal fun LoginCard(session: RepeaterSession, onLogin: (String) -> Unit) {
    // Held only while this card is on screen; never saved.
    var password by remember { mutableStateOf("") }
    AdminCard {
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.meshcore_admin_password)) },
            supportingText = { Text(stringResource(Res.string.meshcore_admin_password_hint)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Button(onClick = { onLogin(password) }, enabled = session.login != RequestState.WAITING) {
            Text(stringResource(Res.string.meshcore_admin_login))
        }
        when (session.login) {
            RequestState.WAITING -> Note(stringResource(Res.string.meshcore_admin_waiting))
            RequestState.NO_ANSWER -> Note(stringResource(Res.string.meshcore_admin_no_answer_login), error = true)
            RequestState.ANSWERED -> LoginResult(session)
            RequestState.IDLE -> Unit
        }
    }
}

@Composable
private fun LoginResult(session: RepeaterSession) {
    val reply = session.loginReply ?: return
    val role = session.role ?: return
    Text(
        text =
        stringResource(
            Res.string.meshcore_admin_logged_in,
            roleLabel(role),
            DateFormatter.formatTime(session.loggedInAt ?: 0L),
        ),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Bold,
        color = if (role == AdminRole.ADMIN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
    val offset = reply.serverTime - (session.loggedInAt ?: 0L) / MILLIS_PER_SECOND
    Note(
        stringResource(
            Res.string.meshcore_admin_node_clock,
            DateFormatter.formatDateTime(reply.serverTime * MILLIS_PER_SECOND),
            formatClockOffset(offset),
        ),
    )
    reply.firmwareLevel?.let { Note(stringResource(Res.string.meshcore_admin_firmware_level, it)) }
    RouteLine(session)
}

@Composable
internal fun RouteLine(session: RepeaterSession) {
    val route = session.route
    val text =
        if (route == null) {
            stringResource(Res.string.meshcore_admin_route_flood)
        } else {
            val size = route.hashSize
            val hops =
                (0 until route.hops).joinToString(" → ") { route.path.substring(it * size, (it + 1) * size).hex() }
            stringResource(Res.string.meshcore_admin_route_direct, hops.ifEmpty { "0" })
        }
    Note(text)
}

@Composable
internal fun StatusCard(session: RepeaterSession, onRefresh: () -> Unit) {
    AdminCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = stringResource(Res.string.meshcore_admin_status), style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(onClick = onRefresh, enabled = session.statusState != RequestState.WAITING) {
            Text(stringResource(Res.string.meshcore_admin_status_refresh))
        }
        when (session.statusState) {
            RequestState.WAITING -> Note(stringResource(Res.string.meshcore_admin_waiting))
            RequestState.NO_ANSWER -> Note(stringResource(Res.string.meshcore_admin_no_answer), error = true)
            else -> Unit
        }
        session.status?.let { status ->
            Note(
                stringResource(
                    Res.string.meshcore_admin_status_at,
                    DateFormatter.formatDateTime(session.statusAt ?: 0L),
                ),
            )
            StatusRows(status)
        }
    }
}

/** A duration as days, hours and minutes, e.g. `3d 4h 12m`; seconds only under a minute. */
internal fun formatDuration(seconds: Long): String {
    val days = seconds / SECONDS_PER_DAY
    val hours = seconds % SECONDS_PER_DAY / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    return when {
        days > 0 -> "${days}d ${hours}h ${minutes}m"
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L
private const val SECONDS_PER_DAY = 86_400L

@Composable
private fun StatusRows(status: MeshCoreRepeaterStatus) {
    val rows =
        listOf(
            stringResource(Res.string.meshcore_admin_battery) to
                "${NumberFormatter.format(status.batteryMillivolts / MILLIVOLTS_PER_VOLT, 2)} V",
            stringResource(Res.string.meshcore_admin_uptime) to formatDuration(status.uptimeSeconds),
            stringResource(Res.string.meshcore_admin_queue) to status.txQueueLength.toString(),
            stringResource(Res.string.meshcore_admin_noise) to MetricFormatter.rssi(status.noiseFloor),
            stringResource(Res.string.meshcore_admin_last_signal) to
                "${MetricFormatter.rssi(status.lastRssi)} · ${MetricFormatter.snr(status.lastSnr)}",
            stringResource(Res.string.meshcore_admin_packets) to "${status.packetsReceived} / ${status.packetsSent}",
            stringResource(Res.string.meshcore_admin_flood) to "${status.receivedFlood} / ${status.sentFlood}",
            stringResource(Res.string.meshcore_admin_direct) to "${status.receivedDirect} / ${status.sentDirect}",
            stringResource(Res.string.meshcore_admin_duplicates) to
                "${status.directDuplicates} / ${status.floodDuplicates}",
            stringResource(Res.string.meshcore_admin_airtime) to
                "${formatDuration(status.airTimeSeconds)} / ${formatDuration(status.receiveAirTimeSeconds)}",
            stringResource(Res.string.meshcore_admin_errors) to status.receiveErrors.toString(),
        )
    rows.forEach { (label, value) -> StatusRow(label, value) }
    // Any error flag set is a problem on the node, so it stays visible in red.
    val flagColor = if (status.errorFlags != 0) MaterialTheme.colorScheme.error else Color.Unspecified
    StatusRow(
        stringResource(Res.string.meshcore_admin_error_flags),
        formatString("0x%04X", status.errorFlags),
        flagColor,
    )
}

@Composable
internal fun StatusRow(label: String, value: String, color: Color = Color.Unspecified) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = color)
    }
}
