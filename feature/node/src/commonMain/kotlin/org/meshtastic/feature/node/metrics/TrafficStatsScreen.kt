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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channels
import org.meshtastic.core.resources.nodes
import org.meshtastic.core.resources.ports
import org.meshtastic.core.resources.relay_stats_tab
import org.meshtastic.core.resources.traffic_stats
import org.meshtastic.core.ui.component.MainAppBar

private const val RELAY_TAB = 3

@Composable
fun TrafficStatsScreen(
    channelViewModel: ChannelStatsViewModel,
    packetViewModel: PacketStatsViewModel,
    nodeViewModel: NodeStatsViewModel,
    relayViewModel: RelayStatsViewModel,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channelStats by channelViewModel.stats.collectAsStateWithLifecycle()
    val portStats by packetViewModel.stats.collectAsStateWithLifecycle()
    val nodes by nodeViewModel.nodes.collectAsStateWithLifecycle()
    val relayStats by relayViewModel.stats.collectAsStateWithLifecycle()
    val relayCollisions by relayViewModel.collisions.collectAsStateWithLifecycle()
    val relayTimeFrame by relayViewModel.timeFrame.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.traffic_stats),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(Res.string.channels)) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(Res.string.ports)) },
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(Res.string.nodes)) },
                )
                Tab(
                    selected = selectedTab == RELAY_TAB,
                    onClick = { selectedTab = RELAY_TAB },
                    text = { Text(stringResource(Res.string.relay_stats_tab)) },
                )
            }
            when (selectedTab) {
                0 -> ChannelTrafficContent(stats = channelStats)

                1 -> PortTrafficContent(stats = portStats)

                RELAY_TAB ->
                    RelayTrafficContent(
                        stats = relayStats,
                        collisions = relayCollisions,
                        timeFrame = relayTimeFrame,
                        onTimeFrame = relayViewModel::setTimeFrame,
                    )

                else -> NodeTrafficStatsContent(nodes = nodes)
            }
        }
    }
}

@Composable
internal fun PieCard(slices: List<TrafficSlice>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        TrafficPieChart(slices = slices, modifier = Modifier.padding(16.dp))
    }
}
