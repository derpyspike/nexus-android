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
@file:OptIn(ExperimentalLayoutApi::class)

package org.meshtastic.feature.node.jencore.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.MeshCoreNeighbours
import org.meshtastic.core.model.MeshCoreOwnerInfo
import org.meshtastic.core.model.MeshCoreTelemetry
import org.meshtastic.core.model.MeshCoreTelemetryReading
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.meshcore_admin_answered_at
import org.meshtastic.core.resources.meshcore_admin_firmware
import org.meshtastic.core.resources.meshcore_admin_guest_info
import org.meshtastic.core.resources.meshcore_admin_guest_note
import org.meshtastic.core.resources.meshcore_admin_neighbours
import org.meshtastic.core.resources.meshcore_admin_neighbours_count
import org.meshtastic.core.resources.meshcore_admin_neighbours_none
import org.meshtastic.core.resources.meshcore_admin_no_answer
import org.meshtastic.core.resources.meshcore_admin_node_name
import org.meshtastic.core.resources.meshcore_admin_owner
import org.meshtastic.core.resources.meshcore_admin_owner_info
import org.meshtastic.core.resources.meshcore_admin_owner_none
import org.meshtastic.core.resources.meshcore_admin_owner_old_firmware
import org.meshtastic.core.resources.meshcore_admin_telemetry
import org.meshtastic.core.resources.meshcore_admin_telemetry_cut
import org.meshtastic.core.resources.meshcore_admin_unreadable
import org.meshtastic.core.resources.meshcore_admin_waiting

/** Owner, telemetry and neighbours: what any signed-in client may ask, guests included. */
@Composable
internal fun GuestInfoCard(session: RepeaterSession, names: MeshCoreHashNames, onQuery: (GuestQuery) -> Unit) {
    AdminCard {
        Text(text = stringResource(Res.string.meshcore_admin_guest_info), style = MaterialTheme.typography.titleMedium)
        Note(stringResource(Res.string.meshcore_admin_guest_note))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GuestQuery.entries.forEach { query ->
                OutlinedButton(
                    onClick = { onQuery(query) },
                    enabled = session.guest[query]?.state != RequestState.WAITING,
                ) {
                    Text(stringResource(queryLabel(query)))
                }
            }
        }
        GuestQuery.entries.forEach { query ->
            session.guest[query]?.let { answer -> GuestAnswerView(query, answer, session, names) }
        }
    }
}

private fun queryLabel(query: GuestQuery) = when (query) {
    GuestQuery.OWNER -> Res.string.meshcore_admin_owner_info
    GuestQuery.TELEMETRY -> Res.string.meshcore_admin_telemetry
    GuestQuery.NEIGHBOURS -> Res.string.meshcore_admin_neighbours
}

@Composable
private fun GuestAnswerView(
    query: GuestQuery,
    answer: GuestAnswer,
    session: RepeaterSession,
    names: MeshCoreHashNames,
) {
    Text(text = stringResource(queryLabel(query)), style = MaterialTheme.typography.titleSmall)
    when (answer.state) {
        RequestState.WAITING -> Note(stringResource(Res.string.meshcore_admin_waiting))

        RequestState.NO_ANSWER -> {
            Note(stringResource(Res.string.meshcore_admin_no_answer), error = true)
            // Owner info needs firmware level 2; an older repeater simply stays quiet.
            val level = session.loginReply?.firmwareLevel
            if (query == GuestQuery.OWNER && (level == null || level < OWNER_INFO_LEVEL)) {
                Note(stringResource(Res.string.meshcore_admin_owner_old_firmware))
            }
        }

        RequestState.ANSWERED -> {
            Note(stringResource(Res.string.meshcore_admin_answered_at, DateFormatter.formatDateTime(answer.at ?: 0L)))
            val data = answer.data
            when (query) {
                GuestQuery.OWNER -> OwnerRows(data?.let(MeshCoreOwnerInfo::read))
                GuestQuery.TELEMETRY -> data?.let { TelemetryRows(MeshCoreTelemetry.read(it)) }
                GuestQuery.NEIGHBOURS -> NeighbourRows(data?.let { MeshCoreNeighbours.read(it) }, names)
            }
        }

        RequestState.IDLE -> Unit
    }
}

private const val OWNER_INFO_LEVEL = 2

@Composable
private fun OwnerRows(info: MeshCoreOwnerInfo?) {
    if (info == null) {
        Note(stringResource(Res.string.meshcore_admin_unreadable), error = true)
        return
    }
    StatusRow(stringResource(Res.string.meshcore_admin_firmware), info.firmwareVersion)
    StatusRow(stringResource(Res.string.meshcore_admin_node_name), info.nodeName)
    if (info.owner.isBlank()) {
        Note(stringResource(Res.string.meshcore_admin_owner_none))
    } else {
        Text(text = stringResource(Res.string.meshcore_admin_owner), style = MaterialTheme.typography.labelMedium)
        SelectionContainer { Text(text = info.owner, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun TelemetryRows(telemetry: MeshCoreTelemetry) {
    telemetry.readings.forEach { reading ->
        StatusRow(label = telemetryLabel(reading), value = telemetryValue(reading))
    }
    // Kept visible rather than dropped: an unknown sensor type cut the list short here.
    if (telemetry.unreadable) Note(stringResource(Res.string.meshcore_admin_telemetry_cut), error = true)
}

private fun telemetryLabel(reading: MeshCoreTelemetryReading): String {
    val kind = reading.kind?.name?.lowercase()?.replace('_', ' ') ?: "gps"
    return "$kind · ch ${reading.channel}"
}

private fun telemetryValue(reading: MeshCoreTelemetryReading): String {
    val lat = reading.latitude
    val lon = reading.longitude
    if (lat != null && lon != null) {
        return "${NumberFormatter.format(lat, GPS_DECIMALS)}, ${NumberFormatter.format(lon, GPS_DECIMALS)} · " +
            "${NumberFormatter.format(reading.value, 1)} m"
    }
    val kind = reading.kind
    val decimals = if (kind == null || kind.divisor == 1.0) 0 else VALUE_DECIMALS
    return listOf(NumberFormatter.format(reading.value, decimals), kind?.unit.orEmpty())
        .filter { it.isNotEmpty() }
        .joinToString(" ")
}

private const val GPS_DECIMALS = 4
private const val VALUE_DECIMALS = 2

@Composable
private fun NeighbourRows(neighbours: MeshCoreNeighbours?, names: MeshCoreHashNames) {
    if (neighbours == null) {
        Note(stringResource(Res.string.meshcore_admin_unreadable), error = true)
        return
    }
    if (neighbours.neighbours.isEmpty()) {
        Note(stringResource(Res.string.meshcore_admin_neighbours_none))
        return
    }
    Note(stringResource(Res.string.meshcore_admin_neighbours_count, neighbours.neighbours.size, neighbours.total))
    neighbours.neighbours.forEach { neighbour ->
        StatusRow(
            label = names.label(neighbour.keyPrefix.hex()),
            value = "${MetricFormatter.snr(neighbour.snr)} · ${formatDuration(neighbour.heardSecondsAgo)}",
        )
    }
}
