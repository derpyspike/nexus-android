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
package org.meshtastic.feature.messaging

import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.model.AckInfo
import org.meshtastic.core.model.Message
import org.meshtastic.core.model.MessageStatus
import org.meshtastic.core.model.Node
import org.meshtastic.core.model.RxSfTier

/**
 * Whether an outgoing message's status line shows the "repeated by N" summary in place of its delivery status.
 *
 * A failed message keeps its failure text. A relay's implicit ACK followed by MAX_RETRANSMIT leaves the ACK list in
 * place with status ERROR; showing "repeated by 1" there would hide that the message was never delivered.
 */
internal fun Message.showsRepeatedBy(): Boolean = fromLocal && acks.isNotEmpty() && status != MessageStatus.ERROR

/** Formats each ACK's return-path relay with the same name+hex spelling used for received chat messages. */
internal fun formatAckSummary(acks: List<AckInfo>, nodes: List<Node>, ourNodeNum: Int?): String =
    acks.joinToString(", ") { formatAck(it, nodes, ourNodeNum) }

private fun formatAck(ack: AckInfo, nodes: List<Node>, ourNodeNum: Int?): String {
    val hex = ack.relayNode?.let { (it and RELAY_MASK).toString(HEX_RADIX).uppercase().padStart(RELAY_HEX_LENGTH, '0') }
    val name =
        ack.relayNode?.let {
            Node.getRelayNode(it, nodes, ourNodeNum)?.user?.short_name?.takeIf { shortName -> shortName.isNotBlank() }
        }
    val relay =
        when {
            name != null && hex != null -> "$name 0x$hex"
            hex != null -> "0x$hex"
            else -> "?"
        }
    val snr = ack.snr?.let { if (it > 0) "+${MetricFormatter.snr(it, 1)}" else MetricFormatter.snr(it, 1) } ?: "—"
    val codingRate = ack.codingRate?.let { "CR ${it + CODING_RATE_OFFSET}" } ?: "CR —"
    val hops = if (ack.hopsUsed >= 0) "${ack.hopsUsed} hops" else "hops —"
    return listOf(
        "Node $relay",
        MetricFormatter.rssi(ack.rssi),
        snr,
        "Δf ${MetricFormatter.frequencyError(ack.frequencyError)}",
        codingRate,
        RxSfTier.of(ack.sfTier)?.compactLabel ?: "SF —",
        hops,
    )
        .joinToString(" · ")
}

private const val RELAY_MASK = 0xFF
private const val HEX_RADIX = 16
private const val RELAY_HEX_LENGTH = 2
private const val CODING_RATE_OFFSET = 4
