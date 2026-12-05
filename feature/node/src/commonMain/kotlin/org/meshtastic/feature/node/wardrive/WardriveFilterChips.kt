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

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.model.wardrive.WardriveSource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.wardrive_all_sources
import org.meshtastic.core.resources.wardrive_candidates
import org.meshtastic.core.resources.wardrive_color_by
import org.meshtastic.core.resources.wardrive_color_relay
import org.meshtastic.core.resources.wardrive_color_rssi
import org.meshtastic.core.resources.wardrive_color_snr
import org.meshtastic.core.resources.wardrive_hops_all
import org.meshtastic.core.resources.wardrive_hops_direct
import org.meshtastic.core.resources.wardrive_hops_relayed
import org.meshtastic.core.resources.wardrive_kind_all
import org.meshtastic.core.resources.wardrive_kind_jencore
import org.meshtastic.core.resources.wardrive_kind_meshtastic
import org.meshtastic.core.resources.wardrive_kind_rnode
import org.meshtastic.core.resources.wardrive_legend_other
import org.meshtastic.core.resources.wardrive_legend_unknown
import org.meshtastic.core.resources.wardrive_no_candidates
import org.meshtastic.core.resources.wardrive_sf_tier_all
import org.meshtastic.core.resources.wardrive_show_estimates
import org.meshtastic.core.resources.wardrive_show_rough
import org.meshtastic.core.resources.wardrive_source_option
import org.meshtastic.core.ui.util.rxSfTierLabel

@Composable
internal fun WardriveFilterRow(
    view: WardriveSessionView,
    filter: WardriveFilter,
    candidates: Map<WardriveSource, List<String>>,
    actions: WardriveFilterActions,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceChip(view = view, filter = filter, candidates = candidates, onSource = actions.onSource)
        MenuChip(
            label = stringResource(filter.kind.labelRes),
            selected = filter.kind != null,
            options = listOf(null) + WardriveKind.entries,
            optionLabel = { stringResource(it.labelRes) },
            onSelect = actions.onKind,
        )
        MenuChip(
            label = stringResource(filter.hops.labelRes),
            selected = filter.hops != HopFilter.ALL,
            options = HopFilter.entries,
            optionLabel = { stringResource(it.labelRes) },
            onSelect = actions.onHops,
        )
        if (view.sfTiers.isNotEmpty()) {
            MenuChip(
                label = sfTierOptionLabel(filter.sfTier),
                selected = filter.sfTier != null,
                options = listOf(null) + view.sfTiers,
                optionLabel = { sfTierOptionLabel(it) },
                onSelect = actions.onSfTier,
            )
        }
        MenuChip(
            label = stringResource(Res.string.wardrive_color_by, stringResource(filter.colorBy.labelRes)),
            selected = false,
            options = WardriveColorBy.entries,
            optionLabel = { stringResource(it.labelRes) },
            onSelect = actions.onColorBy,
        )
        FilterChip(
            selected = filter.showEstimates,
            onClick = { actions.onShowEstimates(!filter.showEstimates) },
            label = { Text(stringResource(Res.string.wardrive_show_estimates)) },
        )
        FilterChip(
            selected = filter.showRough,
            enabled = filter.showEstimates,
            onClick = { actions.onShowRough(!filter.showRough) },
            label = { Text(stringResource(Res.string.wardrive_show_rough)) },
        )
    }
}

private val WardriveKind?.labelRes: StringResource
    get() =
        when (this) {
            null -> Res.string.wardrive_kind_all
            WardriveKind.MESHTASTIC -> Res.string.wardrive_kind_meshtastic
            WardriveKind.JENCORE -> Res.string.wardrive_kind_jencore
            WardriveKind.RNODE -> Res.string.wardrive_kind_rnode
        }

@Composable
private fun sfTierOptionLabel(raw: Int?): String =
    RxSfTier.of(raw)?.let { rxSfTierLabel(it) } ?: stringResource(Res.string.wardrive_sf_tier_all)

private val HopFilter.labelRes: StringResource
    get() =
        when (this) {
            HopFilter.ALL -> Res.string.wardrive_hops_all
            HopFilter.DIRECT -> Res.string.wardrive_hops_direct
            HopFilter.RELAYED -> Res.string.wardrive_hops_relayed
        }

private val WardriveColorBy.labelRes: StringResource
    get() =
        when (this) {
            WardriveColorBy.RSSI -> Res.string.wardrive_color_rssi
            WardriveColorBy.SNR -> Res.string.wardrive_color_snr
            WardriveColorBy.RELAY -> Res.string.wardrive_color_relay
        }

@Composable
private fun <T> MenuChip(
    label: String,
    selected: Boolean,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        FilterChip(selected = selected, onClick = { open = true }, label = { Text(label) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

/** The transmitter picker: each entry with its packet count and the nodes it most likely is. */
@Composable
private fun SourceChip(
    view: WardriveSessionView,
    filter: WardriveFilter,
    candidates: Map<WardriveSource, List<String>>,
    onSource: (WardriveSource?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = filter.source != null,
            onClick = { open = true },
            label = { Text(filter.source?.label ?: stringResource(Res.string.wardrive_all_sources)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.wardrive_all_sources)) },
                onClick = {
                    open = false
                    onSource(null)
                },
            )
            view.sources
                .filter { filter.allows(it.source) }
                .forEach { summary ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    stringResource(
                                        Res.string.wardrive_source_option,
                                        summary.source.label,
                                        summary.packets,
                                    ),
                                )
                                CandidateLine(candidates[summary.source].orEmpty())
                            }
                        },
                        onClick = {
                            open = false
                            onSource(summary.source)
                        },
                    )
                }
        }
    }
}

/** The likely nodes behind a transmitter, or that no known node matches. */
@Composable
internal fun CandidateLine(names: List<String>, modifier: Modifier = Modifier) {
    Text(
        text =
        if (names.isEmpty()) {
            stringResource(Res.string.wardrive_no_candidates)
        } else {
            stringResource(Res.string.wardrive_candidates, names.joinToString(", "))
        },
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The key to the map colours for the chosen colour mode. */
@Composable
internal fun WardriveLegend(
    colorBy: WardriveColorBy,
    relayColors: Map<WardriveSource, Int>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (colorBy) {
            WardriveColorBy.RSSI ->
                RSSI_STEPS.forEachIndexed { index, (floor, color) ->
                    val label = if (floor == Int.MIN_VALUE) "< ${RSSI_STEPS[index - 1].first} dBm" else "≥ $floor dBm"
                    LegendEntry(color = color, label = label)
                }

            WardriveColorBy.SNR ->
                SNR_STEPS.forEachIndexed { index, (floor, color) ->
                    val label =
                        if (floor == Float.NEGATIVE_INFINITY) {
                            "< ${NumberFormatter.format(SNR_STEPS[index - 1].first, 0)} dB"
                        } else {
                            "≥ ${NumberFormatter.format(floor, 0)} dB"
                        }
                    LegendEntry(color = color, label = label)
                }

            WardriveColorBy.RELAY -> {
                relayColors.forEach { (source, color) -> LegendEntry(color = color, label = source.label) }
                LegendEntry(color = UNKNOWN_RSSI_COLOR, label = stringResource(Res.string.wardrive_legend_other))
            }
        }
        if (colorBy != WardriveColorBy.RELAY) {
            LegendEntry(color = UNKNOWN_RSSI_COLOR, label = stringResource(Res.string.wardrive_legend_unknown))
        }
    }
}

@Composable
private fun LegendEntry(color: Int, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(color)))
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}
