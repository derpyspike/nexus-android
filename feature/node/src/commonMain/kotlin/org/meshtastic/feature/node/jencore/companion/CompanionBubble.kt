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
@file:Suppress("TooManyFunctions")

package org.meshtastic.feature.node.jencore.companion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.COMPANION_MAX_ATTEMPTS
import org.meshtastic.core.model.CompanionDelivery
import org.meshtastic.core.model.CompanionMessage
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.model.meshCoreRouteName
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.coding_rate
import org.meshtastic.core.resources.companion_copies
import org.meshtastic.core.resources.companion_delivered
import org.meshtastic.core.resources.companion_delivered_plain
import org.meshtastic.core.resources.companion_failed
import org.meshtastic.core.resources.companion_hash_size_bytes
import org.meshtastic.core.resources.companion_heard_back
import org.meshtastic.core.resources.companion_send_again
import org.meshtastic.core.resources.companion_sending
import org.meshtastic.core.resources.companion_sent
import org.meshtastic.core.resources.frequency_error
import org.meshtastic.core.resources.jencore_hops
import org.meshtastic.core.ui.util.rxSfTierLabel

private const val BUBBLE_WIDTH = 300
private const val MILLIS_PER_SECOND = 1000.0
private const val CODING_RATE_OFFSET = 4
private const val AVATAR_SIZE = 34
private const val BUBBLE_TINT = 0.16f
private const val DARK_SURFACE = 0.5f
private const val LIGHT_TEXT = 0.5f
private const val HUE_DEGREES = 360
private const val FNV_OFFSET = 0x811C9DC5.toInt()
private const val FNV_PRIME = 0x01000193
private const val BYTE_MASK = 0xFF
private const val RUN_GAP_MILLIS = 5 * 60_000L

// Saturation and brightness of a sender's colour, per theme: bright on dark, deep on light.
private const val DARK_SATURATION = 0.45f
private const val DARK_VALUE = 0.95f
private const val LIGHT_SATURATION = 0.75f
private const val LIGHT_VALUE = 0.62f

/** A stable hue (0 to 359) for a sender name, so everyone keeps their colour across chats and restarts. */
internal fun senderHue(name: String): Int {
    var hash = FNV_OFFSET
    name.trim().lowercase().encodeToByteArray().forEach { byte ->
        hash = (hash xor (byte.toInt() and BYTE_MASK)) * FNV_PRIME
    }
    return ((hash % HUE_DEGREES) + HUE_DEGREES) % HUE_DEGREES
}

/** One or two letters for an avatar: the first of the first two words, an emoji kept whole. */
internal fun senderInitials(name: String): String {
    val words = name.trim().split(' ').filter { it.isNotEmpty() }
    return words.take(2).joinToString("") { firstSymbol(it) }.uppercase().ifEmpty { "?" }
}

private fun firstSymbol(word: String): String =
    if (word.length > 1 && word[0].isHighSurrogate()) word.substring(0, 2) else word.substring(0, 1)

/**
 * For each message in time order, whether it starts a new run: another writer, our side changing, or a pause of more
 * than five minutes. Only the first message of a run shows the avatar and the name.
 */
internal fun runStarts(messages: List<CompanionMessage>): List<Boolean> = messages.mapIndexed { index, message ->
    val previous = messages.getOrNull(index - 1)
    previous == null ||
        previous.outgoing != message.outgoing ||
        previous.sender != message.sender ||
        message.at - previous.at > RUN_GAP_MILLIS
}

/** The colour a sender's name and avatar get in this theme. */
@Composable
internal fun senderColor(name: String): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < DARK_SURFACE
    val hue = senderHue(name).toFloat()
    return if (dark) Color.hsv(hue, DARK_SATURATION, DARK_VALUE) else Color.hsv(hue, LIGHT_SATURATION, LIGHT_VALUE)
}

@Composable
private fun SenderAvatar(name: String, color: Color) {
    Box(
        modifier = Modifier.size(AVATAR_SIZE.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            senderInitials(name),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (color.luminance() > LIGHT_TEXT) Color.Black else Color.White,
            maxLines = 1,
        )
    }
}

/**
 * One message. Theirs sit on the left with the writer's coloured avatar and name at the start of a run and a bubble
 * tinted in that colour; ours sit on the right. A tap shows how it travelled.
 */
@Composable
internal fun MessageBubble(
    message: CompanionMessage,
    names: MeshCoreHashNames,
    startsRun: Boolean,
    onResend: (() -> Unit)?,
) {
    val sender = message.sender?.takeUnless { message.outgoing }
    val color = sender?.let { senderColor(it) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = if (startsRun) 6.dp else 0.dp),
        horizontalArrangement = if (message.outgoing) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!message.outgoing) {
            if (sender != null && color != null && startsRun) {
                SenderAvatar(sender, color)
            } else {
                Spacer(Modifier.size(AVATAR_SIZE.dp))
            }
            Spacer(Modifier.size(8.dp))
        }
        Column(horizontalAlignment = if (message.outgoing) Alignment.End else Alignment.Start) {
            if (sender != null && color != null && startsRun) {
                Text(
                    sender,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp).widthIn(max = BUBBLE_WIDTH.dp),
                )
            }
            BubbleCard(message = message, names = names, tint = color, startsRun = startsRun, onResend = onResend)
        }
    }
}

@Composable
private fun BubbleCard(
    message: CompanionMessage,
    names: MeshCoreHashNames,
    tint: Color?,
    startsRun: Boolean,
    onResend: (() -> Unit)?,
) {
    var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
    val corner = 14.dp
    val tail = if (startsRun) 4.dp else corner
    val shape =
        if (message.outgoing) {
            RoundedCornerShape(topStart = corner, topEnd = tail, bottomEnd = corner, bottomStart = corner)
        } else {
            RoundedCornerShape(topStart = tail, topEnd = corner, bottomEnd = corner, bottomStart = corner)
        }
    val base = MaterialTheme.colorScheme.surfaceVariant
    val container =
        when {
            message.outgoing -> MaterialTheme.colorScheme.primaryContainer
            tint != null -> tint.copy(alpha = BUBBLE_TINT).compositeOver(base)
            else -> base
        }
    Card(
        modifier = Modifier.widthIn(max = BUBBLE_WIDTH.dp).clickable { expanded = !expanded },
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(message.text, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = bubbleFooter(message),
                style = MaterialTheme.typography.labelSmall,
                color =
                if (message.delivery == CompanionDelivery.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (message.delivery == CompanionDelivery.FAILED && onResend != null) {
                TextButton(onClick = onResend) { Text(stringResource(Res.string.companion_send_again)) }
            }
            AnimatedVisibility(visible = expanded) { MessageDetails(message, names) }
        }
    }
}

@Composable
private fun bubbleFooter(message: CompanionMessage): String {
    val parts = mutableListOf(DateFormatter.formatTime(message.at))
    when (message.delivery) {
        CompanionDelivery.SENDING ->
            parts += stringResource(Res.string.companion_sending, message.attempts, COMPANION_MAX_ATTEMPTS)

        CompanionDelivery.DELIVERED ->
            parts +=
                message.roundTripMillis?.let {
                    stringResource(Res.string.companion_delivered, formatSeconds(it))
                } ?: stringResource(Res.string.companion_delivered_plain)

        CompanionDelivery.FAILED -> parts += stringResource(Res.string.companion_failed)

        CompanionDelivery.SENT ->
            parts +=
                if (message.echoes > 0) {
                    stringResource(Res.string.companion_heard_back, message.echoes)
                } else {
                    stringResource(Res.string.companion_sent)
                }

        CompanionDelivery.RECEIVED -> {
            message.hops?.let { parts += stringResource(Res.string.jencore_hops, it) }
            message.rssi?.let { parts += MetricFormatter.rssi(it) }
            message.snr?.let { parts += MetricFormatter.snr(it) }
        }
    }
    message.region?.let { parts += it }
    return parts.joinToString(" · ")
}

private fun formatSeconds(millis: Long): String = NumberFormatter.format(millis / MILLIS_PER_SECOND, 1) + " s"

/** How the message travelled and how the radio heard it, as the chat view shows it for bridged messages. */
@Composable
private fun MessageDetails(message: CompanionMessage, names: MeshCoreHashNames) {
    val lines = buildList {
        message.routeType?.let { route ->
            add(listOfNotNull(meshCoreRouteName(route), message.region).joinToString(" · "))
        }
        val hops = message.hops ?: message.path.size.takeIf { message.routeType != null && !message.outgoing }
        if (hops != null || message.hashSize != null) {
            add(
                listOfNotNull(
                    hops?.let { stringResource(Res.string.jencore_hops, it) },
                    message.hashSize?.let { stringResource(Res.string.companion_hash_size_bytes, it) },
                )
                    .joinToString(" · "),
            )
        }
        if (message.path.isNotEmpty()) add(message.path.joinToString(" → ") { hash -> named(hash, names) })
        val signal =
            listOfNotNull(
                message.rssi?.let { MetricFormatter.rssi(it) },
                message.snr?.let { MetricFormatter.snr(it) },
                message.frequencyError?.let {
                    stringResource(Res.string.frequency_error, MetricFormatter.frequencyError(it))
                },
                message.codingRate?.let { stringResource(Res.string.coding_rate, it + CODING_RATE_OFFSET) },
                RxSfTier.of(message.sfTier)?.let { rxSfTierLabel(it) },
            )
        if (signal.isNotEmpty()) add(signal.joinToString(" · "))
        if (message.copies > 1) add(stringResource(Res.string.companion_copies, message.copies))
        message.otherPaths.forEach { path ->
            add(
                "↳ " +
                    path.split(">").filter { it.isNotEmpty() }.joinToString(" → ") { named(it, names) }.ifEmpty { "–" },
            )
        }
    }
    Column(modifier = Modifier.padding(top = 4.dp)) {
        lines.forEach {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun named(hash: String, names: MeshCoreHashNames): String = names.nameOf(hash)?.let { "$hash $it" } ?: hash
