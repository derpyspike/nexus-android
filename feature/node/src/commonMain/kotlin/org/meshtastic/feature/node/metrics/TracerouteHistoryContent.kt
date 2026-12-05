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
package org.meshtastic.feature.node.metrics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.tracerouteHopName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr
import org.meshtastic.core.resources.traceroute_forward_hops
import org.meshtastic.core.resources.traceroute_hops
import org.meshtastic.core.resources.traceroute_no_response
import org.meshtastic.core.resources.traceroute_observed
import org.meshtastic.core.resources.traceroute_return_hops
import org.meshtastic.core.resources.traceroute_round_trip
import org.meshtastic.core.resources.traceroute_unknown_hop
import org.meshtastic.core.resources.traceroutes_none_ours
import org.meshtastic.core.resources.traceroutes_none_ours_support
import org.meshtastic.core.resources.traceroutes_none_traced_by
import org.meshtastic.core.resources.traceroutes_none_traced_by_support
import org.meshtastic.core.ui.component.EmptyState
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Route
import org.meshtastic.proto.User

/** The traced-by or our-traces tab: one row per trace, newest first; a row opens that node's traceroute history. */
@Composable
internal fun TracerouteHistoryContent(
    points: List<TraceroutePoint>,
    tab: TraceroutesTab,
    getUser: (Int) -> User,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val unknownHopLabel = stringResource(Res.string.traceroute_unknown_hop)
    if (points.isEmpty()) {
        val traced = tab == TraceroutesTab.TRACED_BY
        EmptyState(
            icon = MeshtasticIcons.Route,
            title =
            stringResource(if (traced) Res.string.traceroutes_none_traced_by else Res.string.traceroutes_none_ours),
            supportingText =
            stringResource(
                if (traced) {
                    Res.string.traceroutes_none_traced_by_support
                } else {
                    Res.string.traceroutes_none_ours_support
                },
            ),
            modifier = modifier.fillMaxSize(),
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(points, key = { it.log.uuid }) { point ->
            val nodeNum = point.otherNodeNum
            TracerouteHistoryRow(
                point = point,
                nodeName = nodeNum?.let { tracerouteHopName(it, getUser(it), unknownHopLabel) },
                onClick = nodeNum?.let { num -> { onOpen(num) } },
            )
        }
    }
}

@Composable
private fun TracerouteHistoryRow(
    point: TraceroutePoint,
    nodeName: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier =
            Modifier.fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = nodeName ?: stringResource(Res.string.traceroute_unknown_hop),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = DateFormatter.formatDateTime(point.log.received_date),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TracerouteOutcomeLine(point)
            TracerouteSignalLine(point)
        }
    }
}

/** What came of the trace: the hops each way and the round trip, the hops toward us, or that nothing came back. */
@Composable
private fun TracerouteOutcomeLine(point: TraceroutePoint) {
    val text =
        when (point.kind) {
            TracerouteKind.TRACED_BY -> {
                val hops = point.route?.route?.size ?: 0
                pluralStringResource(Res.plurals.traceroute_hops, hops, hops)
            }

            TracerouteKind.REQUESTED,
            TracerouteKind.OBSERVED,
            -> outcomeText(point)
        }
    val failed = point.kind == TracerouteKind.REQUESTED && point.result == null
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun outcomeText(point: TraceroutePoint): String {
    if (point.result == null) return stringResource(Res.string.traceroute_no_response)
    val parts = buildList {
        if (point.kind == TracerouteKind.OBSERVED) add(stringResource(Res.string.traceroute_observed))
        point.forwardHops?.let { add(formatString("%s: %d", stringResource(Res.string.traceroute_forward_hops), it)) }
        point.returnHops?.let { add(formatString("%s: %d", stringResource(Res.string.traceroute_return_hops), it)) }
        point.roundTripSeconds?.let {
            add(
                formatString(
                    "%s: %s s",
                    stringResource(Res.string.traceroute_round_trip),
                    NumberFormatter.format(it, 1),
                ),
            )
        }
    }
    return parts.joinToString(" · ")
}

/** The reception the row is about: the answer to our trace, or the other node's request. */
@Composable
private fun TracerouteSignalLine(point: TraceroutePoint) {
    val packet = point.result ?: return
    val parts = buildList {
        packet.rssi?.takeIf { it != 0 }?.let { add("${stringResource(Res.string.rssi)} ${MetricFormatter.rssi(it)}") }
        packet.snr?.let { add("${stringResource(Res.string.snr)} ${MetricFormatter.snr(it)}") }
    }
    if (parts.isEmpty()) return
    Text(
        text = parts.joinToString(" · "),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
