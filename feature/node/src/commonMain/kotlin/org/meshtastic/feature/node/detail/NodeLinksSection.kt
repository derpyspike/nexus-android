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
package org.meshtastic.feature.node.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.model.Node
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.mesh_link_last_seen
import org.meshtastic.core.resources.node_links_more
import org.meshtastic.core.resources.node_links_note
import org.meshtastic.core.resources.node_links_title
import org.meshtastic.feature.node.component.SectionCard
import org.meshtastic.feature.node.metrics.NodeLinksState
import org.meshtastic.feature.node.metrics.directionText
import org.meshtastic.feature.node.metrics.labelRes
import org.meshtastic.feature.node.metrics.snrColor

private const val COLLAPSED_LINKS = 5

/**
 * The links seen going through this node: for each other node, the SNR at which this node heard it and the SNR at which
 * it heard this node, as far as stored traceroutes and neighbour reports say. Read-only; it asks for nothing.
 */
@Composable
internal fun NodeLinksSection(node: Node, state: NodeLinksState, modifier: Modifier = Modifier) {
    val nodeName = node.user.short_name.ifBlank { node.user.long_name }
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionCard(title = Res.string.node_links_title, modifier = modifier) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(Res.string.node_links_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val shown = if (expanded) state.links else state.links.take(COLLAPSED_LINKS)
            shown.forEach { link ->
                val other = state.names[link.other].orEmpty()
                Column {
                    Text(text = other, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = directionText(other, nodeName, link.heardHere),
                        style = MaterialTheme.typography.bodySmall,
                        color = snrColor(link.heardHere?.lastSnr) ?: MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = directionText(nodeName, other, link.heardThere),
                        style = MaterialTheme.typography.bodySmall,
                        color = snrColor(link.heardThere?.lastSnr) ?: MaterialTheme.colorScheme.onSurface,
                    )
                    val sources = link.sources.map { stringResource(it.labelRes) }.joinToString(", ")
                    Text(
                        text =
                        stringResource(
                            Res.string.mesh_link_last_seen,
                            DateFormatter.formatRelativeTime(link.lastTime),
                            sources,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!expanded && state.links.size > COLLAPSED_LINKS) {
                TextButton(onClick = { expanded = true }) {
                    Text(stringResource(Res.string.node_links_more, state.links.size - COLLAPSED_LINKS))
                }
            }
        }
    }
}
