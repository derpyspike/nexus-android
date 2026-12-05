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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.model.ZeroHopTracerouteBatch
import org.meshtastic.core.model.ZeroHopTracerouteReply
import org.meshtastic.core.model.getTracerouteResponse
import org.meshtastic.core.model.tracerouteHopName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.coding_rate
import org.meshtastic.core.resources.frequency_error
import org.meshtastic.core.resources.mesh_graph
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr
import org.meshtastic.core.resources.traceroute
import org.meshtastic.core.resources.traceroute_direct
import org.meshtastic.core.resources.traceroute_duration
import org.meshtastic.core.resources.traceroute_route_back_to_us
import org.meshtastic.core.resources.traceroute_route_towards_dest
import org.meshtastic.core.resources.traceroute_unknown_hop
import org.meshtastic.core.resources.traceroutes
import org.meshtastic.core.resources.traceroutes_tab_ours
import org.meshtastic.core.resources.traceroutes_tab_traced_by
import org.meshtastic.core.resources.traceroutes_tab_zero_hop
import org.meshtastic.core.resources.zero_hop_no_batches
import org.meshtastic.core.resources.zero_hop_no_batches_support
import org.meshtastic.core.resources.zero_hop_replies
import org.meshtastic.core.resources.zero_hop_traceroute
import org.meshtastic.core.resources.zero_hop_waiting
import org.meshtastic.core.ui.component.EmptyState
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.CellTower
import org.meshtastic.core.ui.icon.MeshHub
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.util.rxSfTierLabel
import org.meshtastic.feature.node.component.CooldownIconButton
import org.meshtastic.proto.User

/** Nexus reports the raw LoRa header rate; the display denominator is that value + 4. */
private const val CODING_RATE_DISPLAY_OFFSET = 4

/** The tabs of the Traceroutes screen, in display order. */
internal enum class TraceroutesTab {
    ZERO_HOP,
    TRACED_BY,
    OURS,
}

/**
 * Traceroutes across all nodes: zero-hop broadcasts and their replies, traces other nodes ran to us, and the traces
 * this radio ran. A row in the last two tabs opens that node's own traceroute history.
 */
@Composable
fun TraceroutesScreen(
    viewModel: TraceroutesViewModel,
    onNavigateUp: () -> Unit,
    onOpenNodeTraceroutes: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onOpenGraph: () -> Unit = {},
) {
    val lastTraceRouteTime by viewModel.lastTraceRouteTime.collectAsStateWithLifecycle()
    val batches by viewModel.batches.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(TraceroutesTab.ZERO_HOP) }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.traceroutes),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {
                    GraphButton(onOpenGraph)
                    if (selectedTab == TraceroutesTab.ZERO_HOP) {
                        CooldownIconButton(
                            onClick = { viewModel.requestZeroHopTraceroute() },
                            cooldownTimestamp = lastTraceRouteTime,
                        ) {
                            Icon(
                                imageVector = MeshtasticIcons.CellTower,
                                contentDescription = stringResource(Res.string.zero_hop_traceroute),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                TraceroutesTab.entries.forEach { tab ->
                    Tab(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        text = { Text(text = stringResource(tab.titleRes), maxLines = 1) },
                    )
                }
            }
            when (selectedTab) {
                TraceroutesTab.ZERO_HOP ->
                    ZeroHopTracerouteContent(
                        batches = batches,
                        getUser = viewModel::getUser,
                        showLogDetail = viewModel::showLogDetail,
                    )

                TraceroutesTab.TRACED_BY ->
                    TracerouteHistoryContent(
                        points = history.tracedBy,
                        tab = selectedTab,
                        getUser = viewModel::getUser,
                        onOpen = onOpenNodeTraceroutes,
                    )

                TraceroutesTab.OURS ->
                    TracerouteHistoryContent(
                        points = history.ours,
                        tab = selectedTab,
                        getUser = viewModel::getUser,
                        onOpen = onOpenNodeTraceroutes,
                    )
            }
        }
    }
}

private val TraceroutesTab.titleRes: StringResource
    get() =
        when (this) {
            TraceroutesTab.ZERO_HOP -> Res.string.traceroutes_tab_zero_hop
            TraceroutesTab.TRACED_BY -> Res.string.traceroutes_tab_traced_by
            TraceroutesTab.OURS -> Res.string.traceroutes_tab_ours
        }

/**
 * Replies to zero-hop broadcast traceroutes, grouped by request. A broadcast reaches only direct neighbours, so every
 * reply is one hop from us; the signal metrics describe that single reception.
 */
@Composable
private fun ZeroHopTracerouteContent(
    batches: List<ZeroHopTracerouteBatch>,
    getUser: (Int) -> User,
    showLogDetail: (StringResource, AnnotatedString) -> Unit,
    modifier: Modifier = Modifier,
) {
    val unknownHopLabel = stringResource(Res.string.traceroute_unknown_hop)
    val headerTowards = stringResource(Res.string.traceroute_route_towards_dest)
    val headerBack = stringResource(Res.string.traceroute_route_back_to_us)
    val durationTemplate = stringResource(Res.string.traceroute_duration)
    val directLabel = stringResource(Res.string.traceroute_direct)
    val rssiLabel = stringResource(Res.string.rssi)
    val snrLabel = stringResource(Res.string.snr)

    fun getUsername(nodeNum: Int): String = tracerouteHopName(nodeNum, getUser(nodeNum), unknownHopLabel)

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
        showLogDetail(Res.string.traceroute, AnnotatedString(message))
    }

    if (batches.isEmpty()) {
        EmptyState(
            icon = MeshtasticIcons.CellTower,
            title = stringResource(Res.string.zero_hop_no_batches),
            supportingText = stringResource(Res.string.zero_hop_no_batches_support),
            modifier = modifier.fillMaxSize(),
        )
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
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
    val sfTierText = RxSfTier.of(reply.sfTier)?.let { rxSfTierLabel(it) }
    val signalSummary = buildList {
        reply.rssi?.let { add("$rssiLabel ${MetricFormatter.rssi(it)}") }
        reply.snr?.let { add("$snrLabel ${MetricFormatter.snr(it)}") }
        frequencyErrorText?.let(::add)
        codingRateText?.let(::add)
        sfTierText?.let(::add)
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

/** Opens the network graph drawn from the traceroutes already received. */
@Composable
private fun GraphButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(imageVector = MeshtasticIcons.MeshHub, contentDescription = stringResource(Res.string.mesh_graph))
    }
}
