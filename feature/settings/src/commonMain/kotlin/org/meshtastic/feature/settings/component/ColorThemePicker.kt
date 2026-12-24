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
package org.meshtastic.feature.settings.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.choose_color_theme
import org.meshtastic.core.resources.color_theme
import org.meshtastic.core.resources.color_theme_catppuccin
import org.meshtastic.core.resources.color_theme_dracula
import org.meshtastic.core.resources.color_theme_dynamic_active
import org.meshtastic.core.resources.color_theme_everforest
import org.meshtastic.core.resources.color_theme_gruvbox
import org.meshtastic.core.resources.color_theme_jentastic
import org.meshtastic.core.resources.color_theme_nord
import org.meshtastic.core.resources.color_theme_note
import org.meshtastic.core.resources.color_theme_rose_pine
import org.meshtastic.core.resources.color_theme_solarized
import org.meshtastic.core.resources.color_theme_tokyo_night
import org.meshtastic.core.ui.component.ListItem
import org.meshtastic.core.ui.component.MeshtasticDialog
import org.meshtastic.core.ui.icon.Check
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Palette
import org.meshtastic.core.ui.theme.AppPalette

val AppPalette.titleRes: StringResource
    get() =
        when (this) {
            AppPalette.JENTASTIC -> Res.string.color_theme_jentastic
            AppPalette.CATPPUCCIN -> Res.string.color_theme_catppuccin
            AppPalette.TOKYO_NIGHT -> Res.string.color_theme_tokyo_night
            AppPalette.DRACULA -> Res.string.color_theme_dracula
            AppPalette.NORD -> Res.string.color_theme_nord
            AppPalette.GRUVBOX -> Res.string.color_theme_gruvbox
            AppPalette.SOLARIZED -> Res.string.color_theme_solarized
            AppPalette.ROSE_PINE -> Res.string.color_theme_rose_pine
            AppPalette.EVERFOREST -> Res.string.color_theme_everforest
        }

/** The settings row: the chosen colour theme, or that Dynamic colours cover it. */
@Composable
fun ColorThemeRow(current: AppPalette, dynamicActive: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ListItem(
        text = stringResource(Res.string.color_theme),
        modifier = modifier,
        supportingText =
        if (dynamicActive) {
            stringResource(Res.string.color_theme_dynamic_active)
        } else {
            stringResource(current.titleRes)
        },
        leadingIcon = MeshtasticIcons.Palette,
        trailingIcon = null,
        onClick = onClick,
    )
}

/** Every colour theme with its swatch in the current light or dark side; [onPick] gets the chosen one. */
@Composable
fun ColorThemePickerDialog(
    current: AppPalette,
    dark: Boolean,
    onPick: (AppPalette) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MeshtasticDialog(
        title = stringResource(Res.string.choose_color_theme),
        onDismiss = onDismiss,
        text = {
            Column(modifier = modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(Res.string.color_theme_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                AppPalette.entries.forEach { palette ->
                    PaletteRow(palette, palette == current, dark) {
                        onPick(palette)
                        onDismiss()
                    }
                }
            }
        },
    )
}

@Composable
private fun PaletteRow(palette: AppPalette, selected: Boolean, dark: Boolean, onClick: () -> Unit) {
    Row(
        modifier =
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(-SWATCH_OVERLAP.dp)) {
            palette.previewColors(dark).forEach { color ->
                Box(
                    Modifier.size(SWATCH.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                )
            }
        }
        Text(
            stringResource(palette.titleRes),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (selected) Icon(MeshtasticIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

private const val SWATCH = 22
private const val SWATCH_OVERLAP = 6
