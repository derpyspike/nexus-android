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
package org.meshtastic.feature.node.jencore

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.meshCoreRouteName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.companion_message
import org.meshtastic.core.resources.jencore_contact_advert_time
import org.meshtastic.core.resources.jencore_contact_clock_offset
import org.meshtastic.core.resources.jencore_contact_clock_ok
import org.meshtastic.core.resources.jencore_contact_clock_tag
import org.meshtastic.core.resources.jencore_contact_hash_bytes
import org.meshtastic.core.resources.jencore_contact_position
import org.meshtastic.core.resources.jencore_contact_position_invalid
import org.meshtastic.core.resources.jencore_contact_routing
import org.meshtastic.core.resources.jencore_contact_unverified
import org.meshtastic.core.resources.jencore_contacts_one_hop
import org.meshtastic.core.resources.jencore_hops
import org.meshtastic.core.resources.jencore_last_heard
import org.meshtastic.core.resources.jencore_path_label
import org.meshtastic.core.resources.jencore_public_key
import org.meshtastic.core.resources.jencore_route_direct
import org.meshtastic.core.resources.jencore_trace
import org.meshtastic.core.resources.meshcore_admin_manage
import org.meshtastic.core.ui.component.CopyIconButton
import org.meshtastic.core.ui.component.rssiQuality

@Composable
private fun hopsLabel(contact: RawTunnelContact): String = when (contact.hops) {
    0 -> stringResource(Res.string.jencore_route_direct)
    1 -> stringResource(Res.string.jencore_contacts_one_hop)
    else -> stringResource(Res.string.jencore_hops, contact.hops)
}

@Composable
internal fun ContactRow(
    contact: RawTunnelContact,
    expanded: Boolean,
    onClick: () -> Unit,
    onManage: ((RawTunnelContact) -> Unit)? = null,
    onTrace: ((RawTunnelContact) -> Unit)? = null,
    onMessage: ((RawTunnelContact) -> Unit)? = null,
) {
    val keyHex = contact.publicKey.hex()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ContactAvatar(keyHex = keyHex, nodeType = contact.nodeType)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ContactSignalLine(contact)
                }
                Text(
                    text = DateFormatter.formatRelativeTime(contact.lastHeard),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ContactTags(contact = contact, modifier = Modifier.padding(top = 6.dp))
            AnimatedVisibility(visible = expanded) { ContactDetails(contact, keyHex, onManage, onTrace, onMessage) }
        }
    }
}

/** Hops, then RSSI in its quality colour, then SNR. */
@Composable
private fun ContactSignalLine(contact: RawTunnelContact, modifier: Modifier = Modifier) {
    val hops = hopsLabel(contact)
    val rssiColor = contact.rssi?.let { rssiQuality(it).color.invoke() }
    val text = buildAnnotatedString {
        append(hops)
        contact.rssi?.let { rssi ->
            append(" · ")
            withStyle(SpanStyle(color = rssiColor ?: Color.Unspecified, fontWeight = FontWeight.Bold)) {
                append(MetricFormatter.rssi(rssi))
            }
        }
        contact.snr?.let { append(" · ${MetricFormatter.snr(it)}") }
    }
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Small labels for what the advert told us: hash width, route, clock offset and position. */
@Composable
private fun ContactTags(contact: RawTunnelContact, modifier: Modifier = Modifier) {
    val offset = contact.clockOffsetSeconds
    val position = contact.position
    val hasAny =
        contact.hashSize != null ||
            contact.routeType != null ||
            offset != null ||
            position != null ||
            contact.hasInvalidPosition
    if (!hasAny) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        contact.hashSizeLabel?.let { ContactTag(text = it, monospace = true) }
        contact.routeType?.let { ContactTag(text = meshCoreRouteName(it)) }
        offset?.let {
            ContactTag(
                text = stringResource(Res.string.jencore_contact_clock_tag, formatClockOffset(it)),
                warning = contact.clockIsOff,
            )
        }
        position?.let { ContactTag(text = formatPosition(it)) }
        if (contact.hasInvalidPosition) {
            ContactTag(
                text =
                stringResource(
                    Res.string.jencore_contact_position_invalid,
                    contact.latitudeI ?: 0,
                    contact.longitudeI ?: 0,
                ),
                warning = true,
            )
        }
    }
}

@Composable
private fun ContactTag(
    text: String,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
    warning: Boolean = false,
) {
    val background =
        if (warning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest
    val content = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    Text(
        text = text,
        modifier =
        modifier.clip(RoundedCornerShape(6.dp)).background(background).padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        fontFamily = if (monospace) FontFamily.Monospace else null,
        color = content,
        maxLines = 1,
    )
}

@Composable
private fun ContactDetails(
    contact: RawTunnelContact,
    keyHex: String,
    onManage: ((RawTunnelContact) -> Unit)?,
    onTrace: ((RawTunnelContact) -> Unit)?,
    onMessage: ((RawTunnelContact) -> Unit)?,
) {
    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DetailLine(
            label = stringResource(Res.string.jencore_last_heard),
            value = DateFormatter.formatDateTime(contact.lastHeard),
        )
        ContactClockLines(contact)
        contact.position?.let {
            DetailLine(label = stringResource(Res.string.jencore_contact_position), value = formatPosition(it))
        }
        ContactRoutingLine(contact)
        if (contact.pathHashes.isNotEmpty()) {
            DetailLine(
                label = stringResource(Res.string.jencore_path_label),
                value = contact.pathHashes.joinToString(" → ") { it.hex() },
                monospace = true,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.jencore_public_key),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SelectionContainer {
                    Text(text = keyHex, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                }
            }
            CopyIconButton(valueToCopy = keyHex)
        }
        Text(
            text = stringResource(Res.string.jencore_contact_unverified),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Chat nodes and room servers take DMs; repeaters and room servers accept a remote login and pass a TRACE on.
        val admin = contact.nodeType == MESHCORE_TYPE_REPEATER || contact.nodeType == MESHCORE_TYPE_ROOM
        val chat = contact.nodeType != MESHCORE_TYPE_REPEATER && onMessage != null
        if (admin || chat) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (chat) {
                    onMessage?.let { message ->
                        OutlinedButton(onClick = { message(contact) }) {
                            Text(stringResource(Res.string.companion_message))
                        }
                    }
                }
                if (admin) {
                    onManage?.let { manage ->
                        OutlinedButton(onClick = { manage(contact) }) {
                            Text(stringResource(Res.string.meshcore_admin_manage))
                        }
                    }
                }
                if (admin) {
                    onTrace?.let { trace ->
                        OutlinedButton(onClick = { trace(contact) }) { Text(stringResource(Res.string.jencore_trace)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactClockLines(contact: RawTunnelContact) {
    val advertTime = contact.advertTimestamp ?: return
    val offset = contact.clockOffsetSeconds ?: return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DetailLine(
            label = stringResource(Res.string.jencore_contact_advert_time),
            value = DateFormatter.formatDateTime(advertTime * MILLIS_PER_SECOND),
        )
        DetailLine(
            label = stringResource(Res.string.jencore_contact_clock_offset),
            value =
            if (contact.clockIsOff) {
                formatClockOffset(offset)
            } else {
                stringResource(Res.string.jencore_contact_clock_ok, formatClockOffset(offset))
            },
            warning = contact.clockIsOff,
        )
    }
}

@Composable
private fun ContactRoutingLine(contact: RawTunnelContact) {
    val size = contact.hashSize ?: return
    val label = contact.hashSizeLabel ?: return
    val hashes = stringResource(Res.string.jencore_contact_hash_bytes, size, label)
    val value = contact.routeType?.let { "$hashes · ${meshCoreRouteName(it)}" } ?: hashes
    DetailLine(label = stringResource(Res.string.jencore_contact_routing), value = value)
}

@Composable
private fun DetailLine(label: String, value: String, monospace: Boolean = false, warning: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SelectionContainer {
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (monospace) FontFamily.Monospace else null,
                color = if (warning) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        }
    }
}

private const val MILLIS_PER_SECOND = 1000L
