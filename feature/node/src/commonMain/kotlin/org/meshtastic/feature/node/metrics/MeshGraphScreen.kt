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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.mesh_graph
import org.meshtastic.core.resources.mesh_graph_empty
import org.meshtastic.core.resources.mesh_graph_hint
import org.meshtastic.core.resources.mesh_graph_note
import org.meshtastic.core.resources.mesh_graph_selected
import org.meshtastic.core.resources.mesh_graph_summary
import org.meshtastic.core.resources.mesh_link_direction
import org.meshtastic.core.resources.mesh_link_last_seen
import org.meshtastic.core.resources.mesh_link_never
import org.meshtastic.core.resources.mesh_link_no_snr
import org.meshtastic.core.resources.mesh_link_snr
import org.meshtastic.core.resources.mesh_link_source_neighbor
import org.meshtastic.core.resources.mesh_link_source_traceroute
import org.meshtastic.core.ui.component.MainAppBar
import org.meshtastic.feature.node.model.GraphPoint
import org.meshtastic.feature.node.model.LinkDirection
import org.meshtastic.feature.node.model.LinkSource
import org.meshtastic.feature.node.model.MeshLink

private const val MIN_ZOOM = 0.6f
private const val MAX_ZOOM = 6f
private const val GOOD_SNR = -5f
private const val FAIR_SNR = -12f
private const val HALF = 0.5f
private const val DIM = 0.25f
private const val LABEL_GAP = 1.4f
private val GOOD_COLOR = Color(0xFF2E9E5B)
private val FAIR_COLOR = Color(0xFFE0A800)
private val WEAK_COLOR = Color(0xFFD64545)
private val NODE_RADIUS = 7.dp
private val TAP_RADIUS = 24.dp
private val LINK_WIDTH = 2.dp

internal val LinkSource.labelRes: StringResource
    get() =
        when (this) {
            LinkSource.TRACEROUTE -> Res.string.mesh_link_source_traceroute
            LinkSource.NEIGHBOR_INFO -> Res.string.mesh_link_source_neighbor
        }

/** Green, amber or red by SNR; null (grey, chosen by the caller) when no figure was ever reported. */
internal fun snrColor(snr: Float?): Color? = when {
    snr == null -> null
    snr >= GOOD_SNR -> GOOD_COLOR
    snr >= FAIR_SNR -> FAIR_COLOR
    else -> WEAK_COLOR
}

/** One direction of a link in words: the newest SNR, the average and how often it was seen, or that it never was. */
@Composable
internal fun directionText(from: String, to: String, direction: LinkDirection?): String {
    val detail =
        when {
            direction == null -> stringResource(Res.string.mesh_link_never)

            direction.lastSnr == null -> stringResource(Res.string.mesh_link_no_snr, direction.count)

            else ->
                stringResource(
                    Res.string.mesh_link_snr,
                    NumberFormatter.format(direction.lastSnr, 1),
                    NumberFormatter.format(direction.averageSnr ?: direction.lastSnr, 1),
                    direction.count,
                )
        }
    return stringResource(Res.string.mesh_link_direction, from, to, detail)
}

/**
 * The mesh as the app has seen it: nodes on rings around this radio, a line for every pair that a stored traceroute or
 * neighbour report showed hearing each other. Tap a node to list only its links. Nothing on this screen sends a
 * request.
 */
@Composable
fun MeshGraphScreen(viewModel: MeshGraphViewModel, onNavigateUp: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val shownLinks = state.links.filter { selected == null || it.a == selected || it.b == selected }

    Scaffold(
        modifier = modifier,
        topBar = {
            MainAppBar(
                title = stringResource(Res.string.mesh_graph),
                ourNode = null,
                showNodeChip = false,
                canNavigateUp = true,
                onNavigateUp = onNavigateUp,
                onClickChip = {},
                actions = {},
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "note") { Note(stringResource(Res.string.mesh_graph_note)) }
            item(key = "sources") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinkSource.entries.forEach { source ->
                        FilterChip(
                            selected = source in state.sources,
                            onClick = { viewModel.toggleSource(source) },
                            label = { Text(stringResource(source.labelRes)) },
                        )
                    }
                }
            }
            if (state.links.isEmpty()) {
                item(key = "empty") { Note(stringResource(Res.string.mesh_graph_empty)) }
            } else {
                item(key = "summary") {
                    Note(stringResource(Res.string.mesh_graph_summary, state.links.size, state.points.size))
                }
                item(key = "graph") {
                    MeshGraphCanvas(state = state, selected = selected, onSelect = { selected = it })
                }
                item(key = "hint") {
                    val name = selected?.let { state.names[it] }
                    Note(
                        if (name == null) {
                            stringResource(Res.string.mesh_graph_hint)
                        } else {
                            stringResource(Res.string.mesh_graph_selected, name)
                        },
                    )
                }
                items(shownLinks, key = { "${it.a}-${it.b}" }) { link -> LinkCard(link, state.names) }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun GraphPoint.on(size: Size, zoom: Float, pan: Offset): Offset =
    Offset(size.width * (HALF + (x - HALF) * zoom) + pan.x, size.height * (HALF + (y - HALF) * zoom) + pan.y)

@Composable
private fun MeshGraphCanvas(state: MeshGraphState, selected: Int?, onSelect: (Int?) -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val measurer = rememberTextMeasurer()
    val unknown = MaterialTheme.colorScheme.outline
    val nodeColor = MaterialTheme.colorScheme.primary
    val ownColor = MaterialTheme.colorScheme.tertiary
    val labelStyle = MaterialTheme.typography.labelSmall.merge(TextStyle(color = MaterialTheme.colorScheme.onSurface))
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Canvas(
            modifier =
            Modifier.fillMaxWidth()
                .aspectRatio(1f)
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTransformGestures { _, move, change, _ ->
                        zoom = (zoom * change).coerceIn(MIN_ZOOM, MAX_ZOOM)
                        pan += move
                    }
                }
                .pointerInput(state.points, zoom, pan) {
                    detectTapGestures { tap ->
                        val area = Size(size.width.toFloat(), size.height.toFloat())
                        val hit =
                            state.points
                                .mapValues { (it.value.on(area, zoom, pan) - tap).getDistance() }
                                .filterValues { it <= TAP_RADIUS.toPx() }
                                .minByOrNull { it.value }
                                ?.key
                        // Tapping the chosen node again, or empty space, shows every link again.
                        onSelect(hit.takeIf { it != selected })
                    }
                },
        ) {
            state.links.forEach { link ->
                val from = state.points[link.a]?.on(size, zoom, pan) ?: return@forEach
                val to = state.points[link.b]?.on(size, zoom, pan) ?: return@forEach
                val involved = selected == null || link.a == selected || link.b == selected
                drawLine(
                    color = (snrColor(link.weakestSnr) ?: unknown).copy(alpha = if (involved) 1f else DIM),
                    start = from,
                    end = to,
                    strokeWidth = LINK_WIDTH.toPx(),
                )
            }
            state.points.forEach { (num, point) ->
                val at = point.on(size, zoom, pan)
                val radius = NODE_RADIUS.toPx()
                drawCircle(color = if (num == state.ourNodeNum) ownColor else nodeColor, radius = radius, center = at)
                if (num == selected) drawCircle(color = ownColor, radius = radius * LABEL_GAP, center = at, alpha = DIM)
                val label = measurer.measure(state.names[num].orEmpty(), labelStyle)
                val corner = Offset(at.x - label.size.width * HALF, at.y + radius * LABEL_GAP)
                // drawText refuses a layout that starts outside the canvas.
                if (
                    corner.x >= 0 &&
                    corner.y >= 0 &&
                    corner.x + label.size.width <= size.width &&
                    corner.y + label.size.height <= size.height
                ) {
                    drawText(label, topLeft = corner)
                }
            }
        }
    }
}

@Composable
private fun LinkCard(link: MeshLink, names: Map<Int, String>) {
    val a = names[link.a].orEmpty()
    val b = names[link.b].orEmpty()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = "$a ↔ $b", style = MaterialTheme.typography.titleSmall)
            Text(
                text = directionText(a, b, link.aToB),
                style = MaterialTheme.typography.bodySmall,
                color = snrColor(link.aToB?.lastSnr) ?: MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = directionText(b, a, link.bToA),
                style = MaterialTheme.typography.bodySmall,
                color = snrColor(link.bToA?.lastSnr) ?: MaterialTheme.colorScheme.onSurface,
            )
            val sources = link.sources.map { stringResource(it.labelRes) }.joinToString(", ")
            Note(
                stringResource(
                    Res.string.mesh_link_last_seen,
                    DateFormatter.formatRelativeTime(link.lastTime),
                    sources,
                ),
            )
        }
    }
}
