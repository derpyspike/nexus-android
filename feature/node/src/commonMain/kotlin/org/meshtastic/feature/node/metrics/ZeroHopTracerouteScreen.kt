/*
 * Copyright (c) 2026 Meshtastic LLC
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
@file:Suppress("MagicNumber")

package org.meshtastic.feature.node.metrics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.ZeroHopTracerouteBatch
import org.meshtastic.core.model.ZeroHopTracerouteReply
import org.meshtastic.core.model.getTracerouteResponse
import org.meshtastic.core.model.tracerouteHopName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.coding_rate
import org.meshtastic.core.resources.frequency_error
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr
import org.meshtastic.core.resources.traceroute
import org.meshtastic.core.resources.traceroute_direct
import org.meshtastic.core.resources.traceroute_duration
import org.meshtastic.core.resources.traceroute_route_back_to_us
import org.meshtastic.core.resources.traceroute_route_towards_dest
import org.meshtastic.core.resources.traceroute_unknown_hop
import org.meshtastic.core.resources.zero_hop_no_batches
import org.meshtastic.core.resources.zero_hop_no_batches_support
import org.meshtastic.core.resources.zero_hop_replies
import org.meshtastic.core.resources.zero_hop_traceroute
import org.meshtastic.core.resources.zero_hop_waiting
import org.meshtastic.core.ui.component.EmptyState
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.CellTower
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.feature.node.component.CooldownIconButton

/** Nexus reports the raw LoRa header rate; the display denominator is that value + 4. */
private const val CODING_RATE_DISPLAY_OFFSET = 4

/**
 * Replies to zero-hop broadcast traceroutes, grouped by request. A broadcast reaches only direct neighbours, so every
 * reply is one hop from us; the signal metrics describe that single reception.
 */
@Composable
fun ZeroHopTracerouteScreen(
    viewModel: ZeroHopTracerouteViewModel,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val lastTraceRouteTime by viewModel.lastTraceRouteTime.collectAsStateWithLifecycle()
    val unknownHopLabel = stringResource(Res.string.traceroute_unknown_hop)
    val headerTowards = stringResource(Res.string.traceroute_route_towards_dest)
    val headerBack = stringResource(Res.string.traceroute_route_back_to_us)
    val durationTemplate = stringResource(Res.string.traceroute_duration)
    val directLabel = stringResource(Res.string.traceroute_direct)
    val rssiLabel = stringResource(Res.string.rssi)
    val snrLabel = stringResource(Res.string.snr)

    fun getUsername(nodeNum: Int): String = tracerouteHopName(nodeNum, viewModel.getUser(nodeNum), unknownHopLabel)

    fun showDetail(reply: ZeroHopTracerouteReply, signalSummary: String?) {
        val routeText =
            reply.route?.getTracerouteResponse(::getUsername, headerTowards = headerTowards, headerBack = headerBack)
        val message = buildString {
            if (!routeText.isNullOrBlank()) {
                append(routeText)
                append("\n\n")
            }
            append(formatString(durationTemplate, NumberFormatter.format(reply.roundTripMillis / 1000.0, 1)))
            if (!signalSummary.isNullOrBlank()) {
                append("\n")
                append(signalSummary)
            }
        }
        viewModel.showLogDetail(Res.string.traceroute, AnnotatedString(message))
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.zero_hop_traceroute),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {
                    CooldownIconButton(
                        onClick = { viewModel.requestZeroHopTraceroute() },
                        cooldownTimestamp = lastTraceRouteTime,
                    ) {
                        Icon(
                            imageVector = MeshtasticIcons.CellTower,
                            contentDescription = stringResource(Res.string.zero_hop_traceroute),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (batches.isEmpty()) {
            EmptyState(
                icon = MeshtasticIcons.CellTower,
                title = stringResource(Res.string.zero_hop_no_batches),
                supportingText = stringResource(Res.string.zero_hop_no_batches_support),
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(batches, key = { it.requestId }) { batch ->
                    ZeroHopBatchCard(
                        batch = batch,
                        directLabel = directLabel,
                        rssiLabel = rssiLabel,
                        snrLabel = snrLabel,
                        getUsername = ::getUsername,
                        onShowDetail = ::showDetail,
                    )
                }
            }
        }
    }
}

@Composable
private fun ZeroHopBatchCard(
    batch: ZeroHopTracerouteBatch,
    directLabel: String,
    rssiLabel: String,
    snrLabel: String,
    getUsername: (Int) -> String,
    onShowDetail: (ZeroHopTracerouteReply, String?) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = DateFormatter.formatDateTime(batch.sentAtMillis),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = pluralStringResource(Res.plurals.zero_hop_replies, batch.replies.size, batch.replies.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            if (batch.replies.isEmpty()) {
                Text(
                    text = stringResource(Res.string.zero_hop_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                batch.replies.forEachIndexed { index, reply ->
                    if (index > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    ZeroHopReplyRow(
                        reply = reply,
                        name = getUsername(reply.responderNodeNum),
                        directLabel = directLabel,
                        rssiLabel = rssiLabel,
                        snrLabel = snrLabel,
                        onClick = { signalSummary -> onShowDetail(reply, signalSummary) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ZeroHopReplyRow(
    reply: ZeroHopTracerouteReply,
    name: String,
    directLabel: String,
    rssiLabel: String,
    snrLabel: String,
    onClick: (String?) -> Unit,
) {
    val duration =
        stringResource(
            Res.string.traceroute_duration,
            NumberFormatter.format(reply.roundTripMillis / 1000.0, 1),
        )
    val frequencyErrorText =
        reply.frequencyError?.let {
            stringResource(Res.string.frequency_error, MetricFormatter.frequencyError(it))
        }
    val codingRateText =
        reply.codingRate?.let { stringResource(Res.string.coding_rate, it + CODING_RATE_DISPLAY_OFFSET) }
    val signalSummary = buildList {
        reply.rssi?.let { add("$rssiLabel ${MetricFormatter.rssi(it)}") }
        reply.snr?.let { add("$snrLabel ${MetricFormatter.snr(it)}") }
        frequencyErrorText?.let(::add)
        codingRateText?.let(::add)
    }
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" · ")

    Column(
        modifier = Modifier.fillMaxWidth().clickable { onClick(signalSummary) }.padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                text = directLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = duration,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (signalSummary != null) {
            Text(
                text = signalSummary,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
