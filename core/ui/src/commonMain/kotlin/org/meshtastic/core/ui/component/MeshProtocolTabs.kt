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
package org.meshtastic.core.ui.component

import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.protocol_tab_meshcore
import org.meshtastic.core.resources.protocol_tab_meshtastic

/** The two meshes a list screen can show: the radio's Meshtastic one, or the virtual MeshCore companion's. */
enum class MeshProtocolTab {
    MESHTASTIC,
    MESHCORE,
}

/**
 * What the MeshCore side of a list screen draws. It comes from the feature that owns the companion, so the screen that
 * hosts the tabs need not know it. [unread] is the count for the tab's badge.
 */
class MeshCorePane(val unread: @Composable () -> Int = { 0 }, val content: @Composable () -> Unit)

/** The Meshtastic | MeshCore row under a list screen's app bar. */
@Composable
fun MeshProtocolTabs(
    selected: MeshProtocolTab,
    onSelect: (MeshProtocolTab) -> Unit,
    meshCoreUnread: Int,
    modifier: Modifier = Modifier,
) {
    SecondaryTabRow(selectedTabIndex = selected.ordinal, modifier = modifier) {
        Tab(
            selected = selected == MeshProtocolTab.MESHTASTIC,
            onClick = { onSelect(MeshProtocolTab.MESHTASTIC) },
            text = { Text(stringResource(Res.string.protocol_tab_meshtastic)) },
        )
        Tab(
            selected = selected == MeshProtocolTab.MESHCORE,
            onClick = { onSelect(MeshProtocolTab.MESHCORE) },
            text = {
                if (meshCoreUnread > 0) {
                    BadgedBox(badge = { Badge { Text("$meshCoreUnread") } }) {
                        Text(stringResource(Res.string.protocol_tab_meshcore))
                    }
                } else {
                    Text(stringResource(Res.string.protocol_tab_meshcore))
                }
            },
        )
    }
}
