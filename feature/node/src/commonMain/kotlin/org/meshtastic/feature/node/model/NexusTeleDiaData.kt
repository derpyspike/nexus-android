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
package org.meshtastic.feature.node.model

import org.meshtastic.core.model.TeleDiaPart

/** One received TELEDIA part with who sent it and when it arrived. */
data class NexusTeleDiaReceivedPart(val senderNum: Int, val senderName: String, val time: Long, val part: TeleDiaPart)

/**
 * One TELEDIA message as far as it arrived. [days] is null while parts are missing ([missingParts] lists them) or when
 * the joined bytes did not decode ([damaged]).
 */
data class NexusTeleDiaMessage(
    val senderNum: Int,
    val senderName: String,
    val messageId: Int,
    /** When the last part arrived. */
    val time: Long,
    val partCount: Int,
    val missingParts: List<Int>,
    val sizeBytes: Int,
    val days: List<NexusTeleDiaDay>?,
) {
    val complete: Boolean
        get() = missingParts.isEmpty()

    val damaged: Boolean
        get() = complete && days == null
}

/** The parts of one send come 15 s apart (at most 16 of them): a longer pause starts another message. */
private const val MESSAGE_GAP_MS = 30 * 60 * 1000L

/**
 * Joins received parts into messages, newest first. Parts belong together when the same node sent them with the same
 * message id within [MESSAGE_GAP_MS] of each other (the id is a 16-bit counter and comes round again). A part heard
 * twice counts once.
 */
fun nexusTeleDiaMessages(parts: List<NexusTeleDiaReceivedPart>): List<NexusTeleDiaMessage> {
    val groups = ArrayList<MutableList<NexusTeleDiaReceivedPart>>()
    parts
        .sortedBy { it.time }
        .groupBy { it.senderNum to it.part.messageId }
        .values
        .forEach { sameId ->
            groups.add(mutableListOf())
            sameId.forEach { received ->
                val last = groups.last().lastOrNull()
                if (
                    last != null &&
                    (received.time - last.time > MESSAGE_GAP_MS || received.part.partCount != last.part.partCount)
                ) {
                    groups.add(mutableListOf())
                }
                groups.last().add(received)
            }
        }
    return groups.map(::joinParts).sortedByDescending { it.time }
}

private fun joinParts(group: List<NexusTeleDiaReceivedPart>): NexusTeleDiaMessage {
    val first = group.first()
    val count = first.part.partCount
    val byPart = group.associateBy { it.part.part }
    val missing = (0 until count).filterNot { it in byPart }
    val bytes =
        if (missing.isEmpty()) {
            (0 until count).fold(ByteArray(0)) { acc, i -> acc + byPart.getValue(i).part.data.toByteArray() }
        } else {
            null
        }
    return NexusTeleDiaMessage(
        senderNum = first.senderNum,
        senderName = group.last().senderName,
        messageId = first.part.messageId,
        time = group.maxOf { it.time },
        partCount = count,
        missingParts = missing,
        sizeBytes = group.distinctBy { it.part.part }.sumOf { it.part.data.size },
        days = bytes?.let(::decodeNexusTeleDia),
    )
}
