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

import org.meshtastic.core.model.Message
import org.meshtastic.core.model.NodeAddress

/** Where a Nexus command was aimed, which decides whose messages can be its replies. */
sealed interface NexusTarget {
    /** `/nexus-local`: runs on the connected radio, which answers under our own node. */
    data object Local : NexusTarget

    /** `/nexus-device !id`: one node answers. */
    data class Device(val num: Int) : NexusTarget

    /** `/nexus-group name`: every node in that group answers. */
    data class Group(val name: String) : NexusTarget

    /** A plain, short-name or MAC-suffix command: any other node may answer. */
    data object Broadcast : NexusTarget
}

/** The text a command for this target starts with. */
fun NexusTarget.dispatchPrefix(): String = when (this) {
    NexusTarget.Local -> "/nexus-local"
    is NexusTarget.Device -> "/nexus-device ${NodeAddress.numToDefaultId(num)}"
    is NexusTarget.Group -> "/nexus-group $name"
    NexusTarget.Broadcast -> "/nexus"
}

/** A group name the firmware can store: up to eight characters, no spaces. */
fun nexusGroupNameOrNull(input: String): String? =
    input.trim().takeIf { it.isNotEmpty() && it.length <= MAX_GROUP_NAME && it.none(Char::isWhitespace) }

private const val MAX_GROUP_NAME = 8

/**
 * One message that answered a command. A page of a paged answer starts with the firmware's `P<n>: ` number; [page] is
 * that number and [body] the text after it. [text] is always the message exactly as it arrived.
 */
data class NexusReply(val uuid: Long, val time: Long, val senderNum: Int, val senderName: String, val text: String) {
    private val pageMatch = PAGE.find(text)

    val page: Int?
        get() = pageMatch?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

    val body: String
        get() = if (page == null) text else text.substring(pageMatch?.value?.length ?: 0)
}

/**
 * One node's answer to a command, put back in order.
 *
 * Pages cross the mesh as separate packets, so they can arrive out of order or not at all. They are sorted by their
 * number here, and [missingPages] lists the numbers below the highest one seen that never arrived. The firmware does
 * not say how many pages there are, so pages lost after the last one seen cannot be detected.
 */
data class NexusAnswer(
    val senderNum: Int,
    val senderName: String,
    val replies: List<NexusReply>,
    val missingPages: List<Int>,
)

/** A Nexus command we sent and the messages that answered it, oldest reply first. */
data class NexusExchange(
    val uuid: Long,
    /** The command without its dispatch prefix, e.g. `JC STATUS`. */
    val command: String,
    val target: NexusTarget,
    val sentAt: Long,
    val replies: List<NexusReply>,
) {
    /** The replies grouped by the node that sent them, in order of first arrival, each with its pages sorted. */
    val answers: List<NexusAnswer>
        get() =
            replies
                .groupBy { it.senderNum }
                .map { (sender, all) ->
                    val pages = all.filter { it.page != null }.distinctBy { it.page }.sortedBy { it.page }
                    val seen = pages.mapNotNull { it.page }
                    NexusAnswer(
                        senderNum = sender,
                        senderName = all.first().senderName,
                        replies = all.filter { it.page == null } + pages,
                        missingPages = (1..(seen.maxOrNull() ?: 0)).filterNot { it in seen },
                    )
                }

    val isJenCore: Boolean
        get() = command.startsWith("JC ", ignoreCase = true) || command.equals("JC", ignoreCase = true)
}

/** One line of a reply: a `key: value` pair the UI can lay out as a row, or free text. */
sealed interface NexusReplyLine {
    data class Field(val key: String, val value: String) : NexusReplyLine

    data class Text(val text: String) : NexusReplyLine
}

/** How long after a command (or its last reply) a message without a reply id is still taken as part of the answer. */
const val NEXUS_REPLY_WINDOW_MS = 90_000L

private const val MAX_KEY_LENGTH = 32
private val PAGE = Regex("^P(\\d{1,3}): ")
private val COMMAND = Regex("^/(?:nexus|jentastic|jent|jt)(?:-([a-z]+))?\\s+(.+)$", setOf(RegexOption.IGNORE_CASE))

/**
 * The target and bare command of a typed Nexus command, or null when [text] is not one.
 *
 * The `-node` and `-mac` forms name their target in a way only the radios can resolve, so they count as broadcasts here
 * and keep the selector out of the command.
 */
fun parseNexusCommand(text: String): Pair<NexusTarget, String>? {
    val match = COMMAND.matchEntire(text.trim().lineSequence().firstOrNull().orEmpty()) ?: return null
    val suffix = match.groupValues[1].lowercase()
    val rest = match.groupValues[2].trim()
    val selector = rest.substringBefore(' ')
    val afterSelector = rest.substringAfter(' ', "").trim()
    return when (suffix) {
        "" -> NexusTarget.Broadcast to rest
        "local" -> NexusTarget.Local to rest
        "device" -> NodeAddress.idToNum(selector)?.let { NexusTarget.Device(it) to afterSelector }
        "group" -> NexusTarget.Group(selector) to afterSelector
        else -> NexusTarget.Broadcast to afterSelector
    }?.takeIf { it.second.isNotEmpty() }
}

/**
 * Splits a reply into rows for layout only. Replies are free text that differs between firmware versions and was never
 * meant to be parsed, so this never drops, reorders or rewrites anything: a line with a short label before `: ` becomes
 * a label/value row holding exactly that text, and every other line stays as it is.
 */
fun parseNexusReplyLines(text: String): List<NexusReplyLine> = text
    .lineSequence()
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .map { line ->
        val split = line.indexOf(": ")
        val key = if (split > 0) line.substring(0, split).trim() else ""
        val value = if (split > 0) line.substring(split + 2).trim() else ""
        if (key.isEmpty() || key.length > MAX_KEY_LENGTH || value.isEmpty()) {
            NexusReplyLine.Text(line)
        } else {
            NexusReplyLine.Field(key, value)
        }
    }
    .toList()

private class ExchangeBuilder(val message: Message, val target: NexusTarget, val command: String) {
    val replies = mutableListOf<NexusReply>()
    var lastActivity = message.receivedTime

    fun answeredBy(reply: Message): Boolean = when (target) {
        NexusTarget.Local -> reply.fromLocal

        is NexusTarget.Device -> !reply.fromLocal && reply.node.num == target.num

        is NexusTarget.Group,
        NexusTarget.Broadcast,
        -> !reply.fromLocal
    }
}

/**
 * Pairs the Nexus commands in a conversation with their replies, newest command first.
 *
 * A reply belongs to the command it quotes (the firmware sets the reply id to the command's packet id). A message that
 * quotes nothing, such as a later page of a paged answer, joins the newest command its sender could be answering,
 * provided it arrived within [NEXUS_REPLY_WINDOW_MS] of that command's last activity. Messages that match neither rule
 * are ordinary chat and are left out. Nothing here changes the conversation itself.
 */
fun buildNexusExchanges(messages: List<Message>): List<NexusExchange> {
    val builders = mutableListOf<ExchangeBuilder>()
    messages
        .sortedBy { it.receivedTime }
        .forEach { message ->
            val command = if (message.fromLocal) parseNexusCommand(message.text) else null
            if (command != null) {
                builders += ExchangeBuilder(message, command.first, command.second)
            } else {
                builders.ownerOf(message)?.let { owner ->
                    owner.lastActivity = message.receivedTime
                    owner.replies +=
                        NexusReply(
                            uuid = message.uuid,
                            time = message.receivedTime,
                            senderNum = message.node.num,
                            senderName = message.node.user.short_name.ifBlank { message.node.user.long_name },
                            text = message.text,
                        )
                }
            }
        }
    return builders
        .map { NexusExchange(it.message.uuid, it.command, it.target, it.message.receivedTime, it.replies.toList()) }
        .asReversed()
}

private fun List<ExchangeBuilder>.ownerOf(reply: Message): ExchangeBuilder? {
    val quoted = reply.replyId?.takeIf { it != 0 }
    return lastOrNull { quoted != null && it.message.packetId == quoted && it.answeredBy(reply) }
        ?: lastOrNull { it.answeredBy(reply) }?.takeIf { reply.receivedTime - it.lastActivity <= NEXUS_REPLY_WINDOW_MS }
}
