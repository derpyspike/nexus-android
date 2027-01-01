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
@file:Suppress("MagicNumber") // The palettes are their authors' published hex values.

package org.meshtastic.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * One light or dark variant of a colour theme, in the theme's own terms. [deep] is the lowest surface (darker than
 * [background] in a dark variant, lighter in a light one); [layer1] and [layer2] are the raised surfaces, each further
 * from the background. Null fields are worked out from the others.
 */
@Suppress("LongParameterList") // One colour per role; always built with named arguments.
class PaletteSpec(
    val background: Color,
    val layer1: Color,
    val layer2: Color,
    val text: Color,
    val subtext: Color?,
    val outline: Color?,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val error: Color,
    val deep: Color? = null,
)

/**
 * The colour themes the app offers. [JENTASTIC] is the app's own scheme; the others are well-known open source palettes
 * mapped onto Material 3 roles. Values come from each project's published palette (Catppuccin palette.json 1.8.0,
 * folke/tokyonight.nvim night and the day extras, draculatheme.com/spec, nordtheme.com, morhetz/gruvbox,
 * ethanschoonover.com/solarized, rose-pine/palette, sainnhe/everforest medium). Solarized and Rosé Pine Dawn have no
 * second raised surface, so their [PaletteSpec.layer2] is a step darker (or lighter) of their first one, picked here.
 */
enum class AppPalette(val id: String, internal val light: PaletteSpec?, internal val dark: PaletteSpec?) {
    JENTASTIC("jentastic", null, null),
    CATPPUCCIN(
        "catppuccin",
        light =
        PaletteSpec(
            background = Color(0xFFEFF1F5),
            layer1 = Color(0xFFDCE0E8),
            layer2 = Color(0xFFCCD0DA),
            text = Color(0xFF4C4F69),
            subtext = Color(0xFF6C6F85),
            outline = Color(0xFF9CA0B0),
            primary = Color(0xFF8839EF),
            secondary = Color(0xFF1E66F5),
            tertiary = Color(0xFF179299),
            error = Color(0xFFD20F39),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF1E1E2E),
            layer1 = Color(0xFF313244),
            layer2 = Color(0xFF45475A),
            text = Color(0xFFCDD6F4),
            subtext = Color(0xFFA6ADC8),
            outline = Color(0xFF6C7086),
            primary = Color(0xFFCBA6F7),
            secondary = Color(0xFF89B4FA),
            tertiary = Color(0xFF94E2D5),
            error = Color(0xFFF38BA8),
            deep = Color(0xFF11111B),
        ),
    ),
    TOKYO_NIGHT(
        "tokyo-night",
        light =
        PaletteSpec(
            background = Color(0xFFE1E2E7),
            layer1 = Color(0xFFD0D5E3),
            layer2 = Color(0xFFC4C8DA),
            text = Color(0xFF3760BF),
            subtext = Color(0xFF6172B0),
            outline = Color(0xFF848CB5),
            primary = Color(0xFF2E7DE9),
            secondary = Color(0xFF9854F1),
            tertiary = Color(0xFF007197),
            error = Color(0xFFF52A65),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF1A1B26),
            layer1 = Color(0xFF292E42),
            layer2 = Color(0xFF414868),
            text = Color(0xFFC0CAF5),
            subtext = Color(0xFFA9B1D6),
            outline = Color(0xFF565F89),
            primary = Color(0xFF7AA2F7),
            secondary = Color(0xFFBB9AF7),
            tertiary = Color(0xFF7DCFFF),
            error = Color(0xFFF7768E),
            deep = Color(0xFF16161E),
        ),
    ),
    DRACULA(
        "dracula",
        // Alucard, Dracula's own light variant.
        light =
        PaletteSpec(
            background = Color(0xFFFFFBEB),
            layer1 = Color(0xFFDEDCCF),
            layer2 = Color(0xFFCECCC0),
            text = Color(0xFF1F1F1F),
            subtext = null,
            outline = Color(0xFF6C664B),
            primary = Color(0xFF644AC9),
            secondary = Color(0xFFA3144D),
            tertiary = Color(0xFF036A96),
            error = Color(0xFFCB3A2A),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF282A36),
            layer1 = Color(0xFF343746),
            layer2 = Color(0xFF44475A),
            text = Color(0xFFF8F8F2),
            subtext = null,
            outline = Color(0xFF6272A4),
            primary = Color(0xFFBD93F9),
            secondary = Color(0xFFFF79C6),
            tertiary = Color(0xFF8BE9FD),
            error = Color(0xFFFF5555),
            deep = Color(0xFF191A21),
        ),
    ),
    NORD(
        "nord",
        light =
        PaletteSpec(
            background = Color(0xFFECEFF4),
            layer1 = Color(0xFFE5E9F0),
            layer2 = Color(0xFFD8DEE9),
            text = Color(0xFF2E3440),
            subtext = Color(0xFF4C566A),
            outline = null,
            primary = Color(0xFF5E81AC),
            secondary = Color(0xFF81A1C1),
            tertiary = Color(0xFFB48EAD),
            error = Color(0xFFBF616A),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF2E3440),
            layer1 = Color(0xFF3B4252),
            layer2 = Color(0xFF434C5E),
            text = Color(0xFFECEFF4),
            subtext = Color(0xFFD8DEE9),
            outline = null,
            primary = Color(0xFF88C0D0),
            secondary = Color(0xFF81A1C1),
            tertiary = Color(0xFFB48EAD),
            error = Color(0xFFBF616A),
        ),
    ),
    GRUVBOX(
        "gruvbox",
        light =
        PaletteSpec(
            background = Color(0xFFFBF1C7),
            layer1 = Color(0xFFEBDBB2),
            layer2 = Color(0xFFD5C4A1),
            text = Color(0xFF3C3836),
            subtext = Color(0xFF7C6F64),
            outline = Color(0xFF928374),
            primary = Color(0xFFAF3A03),
            secondary = Color(0xFF076678),
            tertiary = Color(0xFF427B58),
            error = Color(0xFF9D0006),
            deep = Color(0xFFF9F5D7),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF282828),
            layer1 = Color(0xFF3C3836),
            layer2 = Color(0xFF504945),
            text = Color(0xFFEBDBB2),
            subtext = Color(0xFFA89984),
            outline = Color(0xFF928374),
            primary = Color(0xFFFE8019),
            secondary = Color(0xFF83A598),
            tertiary = Color(0xFF8EC07C),
            error = Color(0xFFFB4934),
            deep = Color(0xFF1D2021),
        ),
    ),
    SOLARIZED(
        "solarized",
        light =
        PaletteSpec(
            background = Color(0xFFFDF6E3),
            layer1 = Color(0xFFEEE8D5),
            layer2 = Color(0xFFE4DDC8),
            text = Color(0xFF586E75),
            subtext = Color(0xFF657B83),
            outline = Color(0xFF93A1A1),
            primary = Color(0xFF268BD2),
            secondary = Color(0xFF2AA198),
            tertiary = Color(0xFFD33682),
            error = Color(0xFFDC322F),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF002B36),
            layer1 = Color(0xFF073642),
            layer2 = Color(0xFF0E4351),
            text = Color(0xFF93A1A1),
            subtext = Color(0xFF839496),
            outline = Color(0xFF586E75),
            primary = Color(0xFF268BD2),
            secondary = Color(0xFF2AA198),
            tertiary = Color(0xFFD33682),
            error = Color(0xFFDC322F),
        ),
    ),
    ROSE_PINE(
        "rose-pine",
        light =
        PaletteSpec(
            background = Color(0xFFFAF4ED),
            layer1 = Color(0xFFF2E9E1),
            layer2 = Color(0xFFE6DCD3),
            text = Color(0xFF464261),
            subtext = Color(0xFF797593),
            outline = Color(0xFF9893A5),
            primary = Color(0xFF907AA9),
            secondary = Color(0xFFD7827E),
            tertiary = Color(0xFF286983),
            error = Color(0xFFB4637A),
            deep = Color(0xFFFFFAF3),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF191724),
            layer1 = Color(0xFF1F1D2E),
            layer2 = Color(0xFF26233A),
            text = Color(0xFFE0DEF4),
            subtext = Color(0xFF908CAA),
            outline = Color(0xFF6E6A86),
            primary = Color(0xFFC4A7E7),
            secondary = Color(0xFFEBBCBA),
            tertiary = Color(0xFF9CCFD8),
            error = Color(0xFFEB6F92),
        ),
    ),
    EVERFOREST(
        "everforest",
        light =
        PaletteSpec(
            background = Color(0xFFFDF6E3),
            layer1 = Color(0xFFEFEBD4),
            layer2 = Color(0xFFE6E2CC),
            text = Color(0xFF5C6A72),
            subtext = Color(0xFF829181),
            outline = Color(0xFF939F91),
            primary = Color(0xFF8DA101),
            secondary = Color(0xFF3A94C5),
            tertiary = Color(0xFFDF69BA),
            error = Color(0xFFF85552),
        ),
        dark =
        PaletteSpec(
            background = Color(0xFF2D353B),
            layer1 = Color(0xFF343F44),
            layer2 = Color(0xFF3D484D),
            text = Color(0xFFD3C6AA),
            subtext = Color(0xFF9DA9A0),
            outline = Color(0xFF859289),
            primary = Color(0xFFA7C080),
            secondary = Color(0xFF7FBBB3),
            tertiary = Color(0xFFD699B6),
            error = Color(0xFFE67E80),
            deep = Color(0xFF232A2E),
        ),
    ),
    ;

    /** The Material scheme for this theme, or null for [JENTASTIC], which keeps the app's own. */
    fun colorScheme(dark: Boolean): ColorScheme? = (if (dark) this.dark else light)?.toColorScheme(dark)

    /** Background, primary, secondary and tertiary, for a swatch in the picker. */
    fun previewColors(dark: Boolean): List<Color> {
        val scheme = colorScheme(dark) ?: if (dark) darkScheme else lightScheme
        return listOf(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary)
    }

    companion object {
        /** The palette a stored id names; anything unknown is the app's own. */
        fun fromId(id: String?): AppPalette = entries.firstOrNull { it.id == id } ?: JENTASTIC
    }
}

/** Whichever of [first] and [second] reads better on [color], preferring [first] when it is readable. */
private fun readableOn(color: Color, first: Color, second: Color): Color = if (
    contrastRatio(color, first) >= MIN_TEXT_CONTRAST || contrastRatio(color, first) >= contrastRatio(color, second)
) {
    first
} else {
    second
}

@Suppress("LongMethod")
private fun PaletteSpec.toColorScheme(dark: Boolean): ColorScheme {
    val deep = deep ?: lerp(background, if (dark) Color.Black else Color.White, if (dark) 0.25f else 0.6f)
    val subtext = subtext ?: lerp(text, background, 0.3f)
    val outline = outline ?: lerp(subtext, background, 0.4f)
    val containerMix = if (dark) 0.3f else 0.2f
    fun container(accent: Color) = lerp(background, accent, containerMix)
    fun on(accent: Color) = readableOn(accent, background, text)
    fun onContainer(accent: Color) = readableOn(container(accent), lerp(text, accent, 0.35f), text)
    val low = lerp(background, layer1, 0.4f)
    val mid = lerp(background, layer1, 0.75f)
    val base =
        if (dark) {
            darkColorScheme(primary = primary)
        } else {
            lightColorScheme(primary = primary)
        }
    return base.copy(
        primary = primary,
        onPrimary = on(primary),
        primaryContainer = container(primary),
        onPrimaryContainer = onContainer(primary),
        inversePrimary = lerp(primary, if (dark) Color.Black else Color.White, 0.35f),
        secondary = secondary,
        onSecondary = on(secondary),
        secondaryContainer = container(secondary),
        onSecondaryContainer = onContainer(secondary),
        tertiary = tertiary,
        onTertiary = on(tertiary),
        tertiaryContainer = container(tertiary),
        onTertiaryContainer = onContainer(tertiary),
        error = error,
        onError = on(error),
        errorContainer = container(error),
        onErrorContainer = onContainer(error),
        background = background,
        onBackground = text,
        surface = background,
        onSurface = text,
        surfaceVariant = layer1,
        onSurfaceVariant = subtext,
        surfaceTint = primary,
        inverseSurface = text,
        inverseOnSurface = background,
        outline = outline,
        outlineVariant = layer2,
        scrim = Color.Black,
        surfaceDim = if (dark) deep else layer1,
        surfaceBright = if (dark) layer2 else deep,
        surfaceContainerLowest = deep,
        surfaceContainerLow = low,
        surfaceContainer = mid,
        surfaceContainerHigh = layer1,
        surfaceContainerHighest = layer2,
    )
}
