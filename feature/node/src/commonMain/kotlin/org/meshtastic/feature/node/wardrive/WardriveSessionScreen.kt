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
package org.meshtastic.feature.node.wardrive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.wardrive.EstimateQuality
import org.meshtastic.core.model.wardrive.NamedEstimate
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.wardrive
import org.meshtastic.core.resources.wardrive_estimate_good
import org.meshtastic.core.resources.wardrive_estimate_line
import org.meshtastic.core.resources.wardrive_estimate_none
import org.meshtastic.core.resources.wardrive_estimate_rough
import org.meshtastic.core.resources.wardrive_export_csv
import org.meshtastic.core.resources.wardrive_export_failed
import org.meshtastic.core.resources.wardrive_export_geojson
import org.meshtastic.core.resources.wardrive_export_saved
import org.meshtastic.core.resources.wardrive_recording
import org.meshtastic.core.resources.wardrive_stats
import org.meshtastic.core.resources.wardrive_stats_fix
import org.meshtastic.core.resources.wardrive_view_graphs
import org.meshtastic.core.resources.wardrive_view_map
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.core.ui.icon.Download
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.util.LocalWardriveMapProvider
import org.meshtastic.core.ui.util.WardriveMapEstimate
import org.meshtastic.core.ui.util.WardriveMapPoint
import org.meshtastic.core.ui.util.rememberSaveFileLauncher

private const val METERS_PER_KM = 1000.0
private const val COORDINATE_DECIMALS = 5

/** Everything the filter row can change, so the row takes one callback holder instead of seven lambdas. */
internal class WardriveFilterActions(
    val onSource: (WardriveSource?) -> Unit,
    val onKind: (WardriveKind?) -> Unit,
    val onHops: (HopFilter) -> Unit,
    val onSfTier: (Int?) -> Unit,
    val onColorBy: (WardriveColorBy) -> Unit,
    val onShowEstimates: (Boolean) -> Unit,
    val onShowRough: (Boolean) -> Unit,
)

@Composable
fun WardriveSessionScreen(
    viewModel: WardriveSessionViewModel,
    sessionId: Long,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view by viewModel.view.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val candidates by viewModel.candidates.collectAsStateWithLifecycle()
    val recording by viewModel.recording.collectAsStateWithLifecycle()
    val exported by viewModel.exported.collectAsStateWithLifecycle()
    val saveCsv = rememberSaveFileLauncher { uri -> viewModel.exportCsv(uri) }
    val saveGeoJson = rememberSaveFileLauncher { uri -> viewModel.exportGeoJson(uri) }

    val actions =
        remember(viewModel) {
            WardriveFilterActions(
                onSource = viewModel::selectSource,
                onKind = viewModel::selectKind,
                onHops = viewModel::selectHops,
                onSfTier = viewModel::selectSfTier,
                onColorBy = viewModel::selectColorBy,
                onShowEstimates = viewModel::setShowEstimates,
                onShowRough = viewModel::setShowRough,
            )
        }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.wardrive),
                subtitle = if (recording) stringResource(Res.string.wardrive_recording) else null,
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {
                    ExportAction(
                        onCsv = {
                            viewModel.clearExportResult()
                            saveCsv("wardrive-$sessionId.csv", "text/csv")
                        },
                        onGeoJson = {
                            viewModel.clearExportResult()
                            saveGeoJson("wardrive-$sessionId.geojson", "application/geo+json")
                        },
                    )
                },
            )
        },
    ) { padding ->
        SessionBody(
            view = view,
            filter = filter,
            candidates = candidates,
            actions = actions,
            exported = exported,
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

/** Filters, stats, then the map or the graphs, and the chosen transmitter's estimate under them. */
@Suppress("LongParameterList")
@Composable
private fun SessionBody(
    view: WardriveSessionView,
    filter: WardriveFilter,
    candidates: Map<WardriveSource, List<String>>,
    actions: WardriveFilterActions,
    exported: Boolean?,
    modifier: Modifier = Modifier,
) {
    var showGraphs by rememberSaveable { mutableStateOf(false) }
    val visible = remember(view, filter) { view.visiblePackets(filter) }
    val estimates = remember(view, filter) { view.visibleEstimates(filter) }
    val relayColors = remember(view) { view.relayColors() }
    val points =
        remember(visible, filter.colorBy, relayColors) {
            visible.mapNotNull { it.toMapPoint(pointColor(it, filter.colorBy, relayColors)) }
        }
    val mapEstimates = remember(estimates) { estimates.map { it.toMapEstimate() } }
    Column(modifier = modifier) {
        WardriveFilterRow(view = view, filter = filter, candidates = candidates, actions = actions)
        SessionStats(view = view, shown = points.size, exported = exported)
        PrimaryTabRow(selectedTabIndex = if (showGraphs) 1 else 0) {
            Tab(
                selected = !showGraphs,
                onClick = { showGraphs = false },
                text = { Text(stringResource(Res.string.wardrive_view_map)) },
            )
            Tab(
                selected = showGraphs,
                onClick = { showGraphs = true },
                text = { Text(stringResource(Res.string.wardrive_view_graphs)) },
            )
        }
        if (showGraphs) {
            val graphed = remember(view, filter) { view.filteredPackets(filter) }
            WardriveGraphs(packets = graphed, modifier = Modifier.fillMaxWidth().weight(1f))
        } else {
            WardriveLegend(
                colorBy = filter.colorBy,
                relayColors = relayColors,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                LocalWardriveMapProvider.current(points, mapEstimates, Modifier.fillMaxSize())
            }
        }
        EstimatePanel(view = view, filter = filter, candidates = candidates)
    }
}

private fun WardrivePacket.toMapPoint(color: Int): WardriveMapPoint? {
    val lat = latitude
    val lon = longitude
    return if (lat == null || lon == null) null else WardriveMapPoint(lat, lon, color)
}

private fun NamedEstimate.toMapEstimate() = WardriveMapEstimate(
    latitude = estimate.latitude,
    longitude = estimate.longitude,
    radiusMeters = estimate.radiusMeters,
    label = source.label,
    rough = estimate.quality == EstimateQuality.ROUGH,
)

@Composable
private fun SessionStats(view: WardriveSessionView, shown: Int, exported: Boolean?) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
        Text(
            text =
            stringResource(
                Res.string.wardrive_stats,
                view.packets.size,
                shown,
                NumberFormatter.format(view.distanceMeters / METERS_PER_KM, 1),
            ),
            style = MaterialTheme.typography.labelMedium,
        )
        if (view.noFix > 0 || view.staleFix > 0) {
            // Flagged, not hidden: these packets are in the export with their fix state.
            Text(
                text = stringResource(Res.string.wardrive_stats_fix, view.noFix, view.staleFix),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        exported?.let { ok ->
            Text(
                text = stringResource(if (ok) Res.string.wardrive_export_saved else Res.string.wardrive_export_failed),
                style = MaterialTheme.typography.labelMedium,
                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The numbers behind the chosen transmitter's estimate, including why there is none or why it is only rough. */
@Composable
private fun EstimatePanel(
    view: WardriveSessionView,
    filter: WardriveFilter,
    candidates: Map<WardriveSource, List<String>>,
) {
    val source = filter.source ?: return
    val estimate = view.sources.firstOrNull { it.source == source }?.estimate
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        // A zero-hop Meshtastic sender is one known node; every other source is a byte or hash that several share.
        if (source !is WardriveSource.Node) {
            CandidateLine(candidates[source].orEmpty())
        }
        if (estimate == null) {
            Text(text = stringResource(Res.string.wardrive_estimate_none), style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        Text(
            text =
            stringResource(
                if (estimate.quality == EstimateQuality.GOOD) {
                    Res.string.wardrive_estimate_good
                } else {
                    Res.string.wardrive_estimate_rough
                },
            ),
            style = MaterialTheme.typography.labelLarge,
        )
        SelectionContainer {
            Text(
                text =
                stringResource(
                    Res.string.wardrive_estimate_line,
                    NumberFormatter.format(estimate.latitude, COORDINATE_DECIMALS),
                    NumberFormatter.format(estimate.longitude, COORDINATE_DECIMALS),
                    NumberFormatter.format(estimate.radiusMeters, 0),
                    estimate.positions,
                    estimate.samples,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ExportAction(onCsv: () -> Unit, onGeoJson: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = MeshtasticIcons.Download,
                contentDescription = stringResource(Res.string.wardrive_export_csv),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wardrive_export_csv)) },
                onClick = {
                    open = false
                    onCsv()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wardrive_export_geojson)) },
                onClick = {
                    open = false
                    onGeoJson()
                },
            )
        }
    }
}
