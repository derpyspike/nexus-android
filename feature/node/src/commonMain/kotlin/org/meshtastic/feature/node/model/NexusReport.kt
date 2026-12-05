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

/** A stretch of an answer's text, or the place where pages that never arrived belong. */
sealed interface NexusTextPart {
    data class Text(val text: String) : NexusTextPart

    data class Gap(val pages: List<Int>) : NexusTextPart
}

/**
 * One node's answer put back together as text.
 *
 * The firmware cuts a long answer into pages at byte boundaries, in the middle of a line or even of a number, and pages
 * can be lost. So only [lines] may be read as data: lines that arrived whole. A line counts as whole when it came in an
 * unpaged reply, or when a paged line has its ending newline and does not touch a missing page. The text after a page's
 * last newline is never trusted, because whether another page should have followed it cannot be known. [pagedLines] is
 * the part of [lines] that came from pages, which is where a report's own rows are.
 */
data class NexusAssembledAnswer(
    val senderNum: Int,
    val senderName: String,
    val time: Long,
    val parts: List<NexusTextPart>,
    val lines: List<String>,
    val pagedLines: List<String>,
    val missingPages: List<Int>,
) {
    /** Everything that arrived, in order, with nothing marking the gaps. For saving and comparing. */
    val text: String
        get() = parts.filterIsInstance<NexusTextPart.Text>().joinToString("\n") { it.text }
}

/** One leading word made only of symbols is the firmware's signature-status mark, not part of the reply. */
internal fun String.withoutStatusMark(): String {
    val mark = substringBefore(' ')
    return if (mark.length < length && mark.none(Char::isLetterOrDigit)) substring(mark.length).trimStart() else this
}

/** Which firmware wrote a reply, told apart by the tag it puts in front: Nexus writes `JT`, OxiMesh writes `OM`. */
enum class NexusFirmware {
    NEXUS,
    OXIMESH,
}

private const val OXIMESH_TAG = "OM"
private const val NEXUS_TAG = "JT"

/** True when [text] starts with [tag] followed by a space, a colon or nothing. */
private fun startsWithTag(text: String, tag: String): Boolean =
    text.startsWith(tag) && (text.length == tag.length || text[tag.length] == ' ' || text[tag.length] == ':')

/** The firmware that wrote [line], or null when the line carries no tag (a data row, or a page continuing a line). */
internal fun nexusFirmwareOf(line: String): NexusFirmware? {
    val rest = line.trim().withoutStatusMark()
    return when {
        startsWithTag(rest, NEXUS_TAG) -> NexusFirmware.NEXUS
        startsWithTag(rest, OXIMESH_TAG) -> NexusFirmware.OXIMESH
        else -> null
    }
}

/**
 * [text] with OxiMesh's `OM` tag read as Nexus's `JT`, line by line, so one set of parsers reads both firmwares. Only
 * the tag at the start of a line changes (after the status mark, and the second tag of a title such as `OM OM
 * Ignores:`); everything else stays as it is. For parsing only: what is shown keeps the text as it arrived.
 */
internal fun String.withNexusTag(): String = lines().joinToString("\n") { line ->
    val trimmed = line.trimStart()
    val rest = trimmed.withoutStatusMark()
    if (!startsWithTag(rest, OXIMESH_TAG)) return@joinToString line
    val mark = trimmed.substring(0, trimmed.length - rest.length)
    var tail = rest.substring(OXIMESH_TAG.length)
    if (startsWithTag(tail.removePrefix(" "), OXIMESH_TAG) && tail.startsWith(" ")) {
        tail = " " + NEXUS_TAG + tail.substring(1 + OXIMESH_TAG.length)
    }
    line.substring(0, line.length - trimmed.length) + mark + NEXUS_TAG + tail
}

/** The firmware this node's answer came from, by the first reply line that carries a tag; null when none does. */
val NexusAnswer.firmware: NexusFirmware?
    get() = replies.asSequence().flatMap { it.body.lineSequence() }.firstNotNullOfOrNull(::nexusFirmwareOf)

fun NexusAnswer.assembled(): NexusAssembledAnswer {
    val direct = replies.filter { it.page == null }
    val pages = replies.filter { it.page != null }.sortedBy { it.page }
    val parts = mutableListOf<NexusTextPart>()
    val directLines = direct.flatMap { reply ->
        reply.text.withoutStatusMark().withNexusTag().lines().map { it.trimEnd() }
    }
    direct.forEach { parts += NexusTextPart.Text(it.text) }

    val pagedLines = mutableListOf<String>()
    var run = StringBuilder()
    var runStartsAfterGap = false
    var expected = 1
    fun closeRun() {
        if (run.isEmpty()) return
        val text = run.toString()
        parts += NexusTextPart.Text(text)
        val pieces = text.split('\n')
        // The last piece has no newline after it; the first one is the tail of a lost page's line after a gap.
        pagedLines +=
            pieces.dropLast(1).map { it.withNexusTag() }.drop(if (runStartsAfterGap) 1 else 0).map { it.trimEnd() }
        run = StringBuilder()
    }
    pages.forEach { reply ->
        val number = reply.page ?: return@forEach
        if (number != expected) {
            closeRun()
            parts += NexusTextPart.Gap((expected until number).toList())
            runStartsAfterGap = true
        }
        run.append(reply.body)
        expected = number + 1
    }
    closeRun()
    val complete = (directLines + pagedLines).filter { it.isNotBlank() }
    return NexusAssembledAnswer(
        senderNum = senderNum,
        senderName = senderName,
        time = replies.maxOfOrNull { it.time } ?: 0L,
        parts = parts,
        lines = complete,
        pagedLines = pagedLines.filter { it.isNotBlank() },
        missingPages = missingPages,
    )
}

/** The read-only reports the app asks for and lays out. [words] are every way the firmware accepts the command. */
enum class NexusReportKind(val command: String, private val words: Set<String>) {
    FIREWALL_STATS("FIREWALLSTATS", setOf("FIREWALLSTATS", "FWS")),
    HOP_MATRIX("HOPMATRIX", setOf("HOPMATRIX", "HM")),
    CHIP_STATS("LORACHIPSTATS", setOf("LORACHIPSTATS", "LCS")),
    CHANNEL_STATS("CHANNELSTATS", setOf("CHANNELSTATS", "CHS")),
    HEAP("HEAP", setOf("HEAP")),
    RL_BUCKETS("RL BUCKETS", setOf("RL BUCKETS", "RL STATUS", "RL STAT", "RATELIMIT BUCKETS", "RATELIMIT STATUS")),
    CONFIG_DUMP("FULLCONFIGDUMP", setOf("FULLCONFIGDUMP", "FCD")),
    MACROS("MACRO LIST", setOf("MACRO LIST", "MC LIST")),
    CRON("CRON LIST", setOf("CRON LIST", "CRON")),
    ;

    fun matches(command: String): Boolean = command.trim().uppercase().split(WHITESPACE).joinToString(" ") in words

    companion object {
        fun fromName(name: String): NexusReportKind = entries.firstOrNull { it.name == name } ?: FIREWALL_STATS
    }
}

private val WHITESPACE = Regex("\\s+")

/** One node's answer to one request for a report. */
data class NexusReportAnswer(val exchangeUuid: Long, val sentAt: Long, val answer: NexusAssembledAnswer)

/** Every answer to [kind] requests aimed at [target], newest request first. */
fun nexusReportAnswers(
    exchanges: List<NexusExchange>,
    target: NexusTarget,
    kind: NexusReportKind,
): List<NexusReportAnswer> = exchanges
    .filter { it.target == target && kind.matches(it.command) }
    .flatMap { exchange ->
        exchange.answers.map { NexusReportAnswer(exchange.uuid, exchange.sentAt, it.assembled()) }
    }

/** The newest answer of each node, newest first. */
fun List<NexusReportAnswer>.latestPerSender(): List<NexusReportAnswer> = distinctBy { it.answer.senderNum }
