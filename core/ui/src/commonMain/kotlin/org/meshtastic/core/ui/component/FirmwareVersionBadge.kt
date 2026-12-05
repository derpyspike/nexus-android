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

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.model.DeviceVersion
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.firmware_version_badge

private val VERSION_2_8 = DeviceVersion("2.8.0")
private const val VERSION_MAJOR_DIVISOR = 10_000
private const val VERSION_MINOR_DIVISOR = 100

/**
 * A compact firmware marker for the node ID row: `2.8+` from 2.8 onwards, otherwise the major/minor version.
 *
 * A node whose number is the canonical `crc32(public_key)` value is 2.8+ by construction, even before its metadata
 * arrives; that check is [isCanonicalNum]. Without either signal nothing is drawn rather than guessing. The 2.8+
 * styling matches the security indicator's 2.8 behaviour, where signing becomes the baseline.
 */
@Composable
fun FirmwareVersionBadge(firmwareVersion: String?, modifier: Modifier = Modifier, isCanonicalNum: Boolean = false) {
    val version = firmwareVersion?.let(::DeviceVersion)?.takeIf { it.isValid }
    if (version == null && !isCanonicalNum) return
    val is28 = isCanonicalNum || (version != null && version >= VERSION_2_8)
    val label =
        if (is28) {
            "2.8+"
        } else {
            checkNotNull(version)
            "${version.asInt / VERSION_MAJOR_DIVISOR}.${(version.asInt / VERSION_MINOR_DIVISOR) % VERSION_MINOR_DIVISOR}"
        }
    val scheme = MaterialTheme.colorScheme
    val contentDescription = stringResource(Res.string.firmware_version_badge, label)

    Surface(
        modifier = modifier.semantics { this.contentDescription = contentDescription },
        shape = RoundedCornerShape(4.dp),
        color = if (is28) scheme.primaryContainer else scheme.surfaceVariant,
        contentColor = if (is28) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}
