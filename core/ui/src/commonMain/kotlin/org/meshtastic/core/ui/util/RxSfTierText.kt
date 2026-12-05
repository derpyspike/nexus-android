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
package org.meshtastic.core.ui.util

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.rx_sf
import org.meshtastic.core.resources.rx_sf_tier
import org.meshtastic.core.resources.rx_sf_tier_invalid

private const val HEX_RADIX = 16

/**
 * The label for a packet's reception SF and TIER detector: `SF8` on the main detector, `SF8 · tier 3` on a side one. A
 * value outside the documented range is shown as its raw byte with a warning, never dropped.
 */
@Composable
fun rxSfTierLabel(sfTier: RxSfTier): String = when {
    !sfTier.isValid ->
        stringResource(Res.string.rx_sf_tier_invalid, sfTier.raw.toString(HEX_RADIX).uppercase().padStart(2, '0'))

    sfTier.tier == 0 -> stringResource(Res.string.rx_sf, sfTier.spreadingFactor)

    else -> stringResource(Res.string.rx_sf_tier, sfTier.spreadingFactor, sfTier.tier)
}

/** The colour for [rxSfTierLabel]: [normal] for a valid value, the error colour for one outside the range. */
@Composable
@ReadOnlyComposable
fun rxSfTierColor(sfTier: RxSfTier, normal: Color): Color =
    if (sfTier.isValid) normal else MaterialTheme.colorScheme.error
