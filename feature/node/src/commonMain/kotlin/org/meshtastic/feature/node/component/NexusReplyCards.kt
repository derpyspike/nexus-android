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
package org.meshtastic.feature.node.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.DateFormatter
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.nexus_firmware_oximesh
import org.meshtastic.core.resources.nexus_replies
import org.meshtastic.core.resources.nexus_replies_show_all
import org.meshtastic.core.resources.nexus_replies_show_fewer
import org.meshtastic.core.resources.nexus_reply_none
import org.meshtastic.core.resources.nexus_reply_page
import org.meshtastic.core.resources.nexus_reply_pages_missing
import org.meshtastic.core.resources.nexus_reply_waiting
import org.meshtastic.feature.node.model.NEXUS_REPLY_WINDOW_MS
import org.meshtastic.feature.node.model.NexusAnswer
import org.meshtastic.feature.node.model.NexusExchange
import org.meshtastic.feature.node.model.NexusFirmware
import org.meshtastic.feature.node.model.NexusReplyLine
import org.meshtastic.feature.node.model.NexusTarget
import org.meshtastic.feature.node.model.firmware
import org.meshtastic.feature.node.model.parseNexusReplyLines

private const val COLLAPSED_EXCHANGES = 2

/**
 * The newest Nexus commands with their replies as cards. Shows nothing when there are none. The same messages stay in
 * the Nexus channel conversation; this is a second view of them.
 */
@Composable
internal fun NexusRepliesSection(exchanges: List<NexusExchange>, modifier: Modifier = Modifier) {
    if (exchanges.isEmpty()) return
    var showAll by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(Res.string.nexus_replies), style = MaterialTheme.typography.titleMedium)
        (if (showAll) exchanges else exchanges.take(COLLAPSED_EXCHANGES)).forEach { NexusExchangeCard(it) }
        if (exchanges.size > COLLAPSED_EXCHANGES) {
            TextButton(onClick = { showAll = !showAll }) {
                Text(
                    if (showAll) {
                        stringResource(Res.string.nexus_replies_show_fewer)
                    } else {
                        stringResource(Res.string.nexus_replies_show_all, exchanges.size)
                    },
                )
            }
        }
    }
}

@Composable
private fun NexusExchangeCard(exchange: NexusExchange, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = exchange.command,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = DateFormatter.formatDateTime(exchange.sentAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (exchange.replies.isEmpty()) {
                NoReplyLine(exchange.sentAt)
            } else {
                // Several nodes can answer a broadcast, so each answer is labelled with who sent it.
                val named = exchange.target == NexusTarget.Broadcast || exchange.target is NexusTarget.Group
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        exchange.answers.forEach { NexusAnswerBlock(answer = it, showSender = named) }
                    }
                }
            }
        }
    }
}

/** A command still inside the reply window is waiting; one past it got no answer, which is worth seeing in red. */
@Composable
private fun NoReplyLine(sentAt: Long) {
    // Ticks until the reply window closes, so "waiting" turns into "no reply" on its own.
    val waiting by
        produceState(nowMillis - sentAt <= NEXUS_REPLY_WINDOW_MS, sentAt) {
            while (value) {
                delay(REPLY_TICK_MS)
                value = nowMillis - sentAt <= NEXUS_REPLY_WINDOW_MS
            }
        }
    Text(
        text = stringResource(if (waiting) Res.string.nexus_reply_waiting else Res.string.nexus_reply_none),
        style = MaterialTheme.typography.bodySmall,
        color = if (waiting) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun NexusAnswerBlock(answer: NexusAnswer, showSender: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // An OxiMesh node answers the same commands with `OM` where Nexus writes `JT`; say which one this was.
        val oxiMesh = answer.firmware == NexusFirmware.OXIMESH
        if (showSender || oxiMesh) {
            Text(
                text =
                listOfNotNull(
                    answer.senderName.takeIf { showSender },
                    stringResource(Res.string.nexus_firmware_oximesh).takeIf { oxiMesh },
                )
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (answer.missingPages.isNotEmpty()) {
            Text(
                text = stringResource(Res.string.nexus_reply_pages_missing, answer.missingPages.joinToString(", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        answer.replies.forEach { reply ->
            reply.page?.let {
                Text(
                    text = stringResource(Res.string.nexus_reply_page, it),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            parseNexusReplyLines(reply.body).forEach { NexusReplyLineRow(it) }
        }
    }
}

@Composable
private fun NexusReplyLineRow(line: NexusReplyLine) {
    when (line) {
        is NexusReplyLine.Field ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = line.key,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(LABEL_WEIGHT),
                )
                Text(
                    text = line.value,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(VALUE_WEIGHT),
                )
            }

        is NexusReplyLine.Text ->
            Text(text = line.text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

private const val LABEL_WEIGHT = 2f
private const val VALUE_WEIGHT = 3f

private const val REPLY_TICK_MS = 1_000L
