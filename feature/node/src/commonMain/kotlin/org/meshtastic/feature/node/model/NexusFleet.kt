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

/*
 * The fleet view reads only what is already in the Nexus channel's log. Nothing here sends anything: every figure
 * comes from an answer to a request the user made.
 */

/** A single-answer question the fleet and list screens ask. [words] are every way the firmware accepts it. */
enum class NexusQuery(val command: String, private val words: Set<String>) {
    VERSION("VERSION", setOf("VERSION", "V")),
    UPTIME("UPTIME", setOf("UPTIME", "UP")),
    HEAP("HEAP", setOf("HEAP")),
    GROUPS("GROUP LIST", setOf("GROUP LIST", "GROUP")),
    CHANNEL_ALLOW("PRALLOW LIST", setOf("PRALLOW LIST", "PRALLOW", "PRWHITELIST LIST", "PRWHITELIST")),
    CHANNEL_BLOCK("PRBLOCK LIST", setOf("PRBLOCK LIST", "PRBLOCK", "PRBLACKLIST LIST", "PRBLACKLIST")),
    ZERO_HOP("ZH SHORT", setOf("ZH SHORT", "ZH S", "ZH HEX", "ZH SHORT MANUAL", "ZH S MANUAL", "ZH HEX MANUAL")),
    FAVOURITES("FAVS", setOf("FAVS")),
    IGNORED("IGNORED", setOf("IGNORED")),
    NEXUS_IGNORE("NIGN LIST", setOf("NIGN LIST", "NIGN")),
    ;

    fun matches(command: String): Boolean = command.trim().uppercase().split(QUERY_SPACE).joinToString(" ") in words
}

private val QUERY_SPACE = Regex("\\s+")

/** One node's answer to a [NexusQuery], with when the question went out and when the answer came in. */
data class NexusQueryAnswer(
    val exchangeUuid: Long,
    val target: NexusTarget,
    val sentAt: Long,
    val answer: NexusAssembledAnswer,
)

/** Every answer to [query], newest request first; [target] narrows it to requests aimed there. */
fun nexusQueryAnswers(
    exchanges: List<NexusExchange>,
    query: NexusQuery,
    target: NexusTarget? = null,
): List<NexusQueryAnswer> = exchanges
    .filter { (target == null || it.target == target) && query.matches(it.command) }
    .flatMap { exchange ->
        exchange.answers.map { NexusQueryAnswer(exchange.uuid, exchange.target, exchange.sentAt, it.assembled()) }
    }

/** The newest answer of each node. */
fun List<NexusQueryAnswer>.newestPerSender(): List<NexusQueryAnswer> = distinctBy { it.answer.senderNum }

private val VERSION_LINE = Regex("^JT VERSION: (\\S.*)$")
private val UPTIME_LINE = Regex("^JT UPTIME: (\\d+)d (\\d+)h (\\d+)m (\\d+)s$")
private val HEAP_LINE = Regex("^U:(\\d+)\\((\\d+)%\\) F:(\\d+)$")
private val VERSION_NUMBERS = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)")
private const val SECONDS_PER_DAY = 86_400L
private const val SECONDS_PER_HOUR = 3_600L
private const val SECONDS_PER_MINUTE = 60L
private const val UPTIME_DAYS = 1
private const val UPTIME_HOURS = 2
private const val UPTIME_MINUTES = 3
private const val UPTIME_SECONDS = 4
private const val PERCENT_MAX = 100
private const val VERSION_PARTS = 3

/** The firmware version of a `VERSION` answer, or null when no line has that exact shape. */
fun parseVersion(lines: List<String>): String? = lines.firstNotNullOfOrNull {
    VERSION_LINE.matchEntire(it.trim())?.groupValues?.get(1)?.trim()
}

/** The uptime in seconds of an `UPTIME` answer, or null when no line has that exact shape. */
fun parseUptime(lines: List<String>): Long? = lines.firstNotNullOfOrNull { line ->
    UPTIME_LINE.matchEntire(line.trim())?.groupValues?.let { part ->
        val days = part[UPTIME_DAYS].toLongOrNull() ?: return@let null
        val hours = part[UPTIME_HOURS].toLongOrNull() ?: return@let null
        val minutes = part[UPTIME_MINUTES].toLongOrNull() ?: return@let null
        val seconds = part[UPTIME_SECONDS].toLongOrNull() ?: return@let null
        days * SECONDS_PER_DAY + hours * SECONDS_PER_HOUR + minutes * SECONDS_PER_MINUTE + seconds
    }
}

/** The used share of the heap in percent of a `HEAP` answer, or null when no line has that exact shape. */
fun parseHeapPercent(lines: List<String>): Int? = lines.firstNotNullOfOrNull { line ->
    HEAP_LINE.matchEntire(line.trim())?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it in 0..PERCENT_MAX }
}

/** The three leading numbers of a version, for ordering; null when the text does not start with them. */
internal fun versionNumbers(version: String): List<Int>? = VERSION_NUMBERS.find(version.trim())
    ?.groupValues
    ?.drop(1)
    ?.mapNotNull { it.toIntOrNull() }
    ?.takeIf { it.size == VERSION_PARTS }

private fun compareNumbers(a: List<Int>, b: List<Int>): Int =
    a.zip(b).firstOrNull { it.first != it.second }?.let { it.first.compareTo(it.second) } ?: 0

/** How one node's firmware stands against the newest seen in the fleet. */
enum class NexusVersionStanding {
    /** The newest version any node reported. */
    NEWEST,

    /** Lower version numbers than the newest. */
    OLDER,

    /** Same numbers as the newest but a different build text, or a text whose numbers could not be read. */
    DIFFERENT,
}

/**
 * Where each version in [versions] stands. The newest is the one with the highest leading numbers; among several builds
 * with those numbers, the one most nodes run. Nothing is called older on a guess: a version whose numbers cannot be
 * read is only ever [NexusVersionStanding.DIFFERENT].
 */
fun versionStandings(versions: List<String>): Map<String, NexusVersionStanding> {
    val counted = versions.groupingBy { it }.eachCount()
    val numbered = counted.keys.mapNotNull { text -> versionNumbers(text)?.let { text to it } }
    val top = numbered.map { it.second }.maxWithOrNull(::compareNumbers)
    val newest =
        numbered.filter { it.second == top }.maxByOrNull { counted[it.first] ?: 0 }?.first
            ?: counted.maxByOrNull { it.value }?.key
    return counted.keys.associateWith { text ->
        val numbers = versionNumbers(text)
        when {
            text == newest -> NexusVersionStanding.NEWEST
            numbers != null && top != null && compareNumbers(numbers, top) < 0 -> NexusVersionStanding.OLDER
            else -> NexusVersionStanding.DIFFERENT
        }
    }
}

/** What the log holds about one node; a null field was never asked for, or its answer could not be read. */
data class NexusFleetRow(
    val nodeNum: Int,
    val name: String,
    val version: String? = null,
    val standing: NexusVersionStanding? = null,
    val uptimeSeconds: Long? = null,
    val heapPercent: Int? = null,
    val processed: Long? = null,
    val dropped: Long? = null,
    /** When the newest of the answers above arrived, in epoch milliseconds. */
    val lastAnswer: Long = 0,
) {
    /** Dropped packets as a share of processed ones, 0 to 1. */
    val dropShare: Float?
        get() {
            val all = processed?.takeIf { it > 0 } ?: return null
            return dropped?.let { it.toFloat() / all }
        }
}

private fun NexusFleetRow.badness(): Int = when (standing) {
    NexusVersionStanding.OLDER -> 2
    NexusVersionStanding.DIFFERENT -> 1
    else -> 0
}

/**
 * One row per node that answered any of the fleet questions, whatever the request was aimed at. Worst first: older
 * firmware, then the fullest heap.
 */
fun nexusFleetRows(exchanges: List<NexusExchange>): List<NexusFleetRow> {
    val versions = nexusQueryAnswers(exchanges, NexusQuery.VERSION).newestPerSender()
    val uptimes = nexusQueryAnswers(exchanges, NexusQuery.UPTIME).newestPerSender()
    val heaps = nexusQueryAnswers(exchanges, NexusQuery.HEAP).newestPerSender()
    val stats =
        exchanges
            .filter { NexusReportKind.FIREWALL_STATS.matches(it.command) }
            .flatMap { it.answers }
            .map { it.assembled() }
            .distinctBy { it.senderNum }
    val rows = mutableMapOf<Int, NexusFleetRow>()
    fun update(answer: NexusAssembledAnswer, change: (NexusFleetRow) -> NexusFleetRow) {
        val row = rows[answer.senderNum] ?: NexusFleetRow(answer.senderNum, answer.senderName)
        rows[answer.senderNum] = change(row).copy(lastAnswer = maxOf(row.lastAnswer, answer.time))
    }
    versions.forEach { item -> update(item.answer) { it.copy(version = parseVersion(item.answer.lines)) } }
    uptimes.forEach { item -> update(item.answer) { it.copy(uptimeSeconds = parseUptime(item.answer.lines)) } }
    heaps.forEach { item -> update(item.answer) { it.copy(heapPercent = parseHeapPercent(item.answer.lines)) } }
    stats.forEach { answer ->
        val counters = parseFirewallStats(answer.lines).filter { it.group == "Total" }
        update(answer) { row ->
            row.copy(
                processed = counters.firstOrNull { it.label == "Processed" }?.value,
                dropped = counters.firstOrNull { it.label == "Dropped" }?.value,
            )
        }
    }
    val standings = versionStandings(rows.values.mapNotNull { it.version })
    return rows.values
        .map { it.copy(standing = it.version?.let(standings::get)) }
        .sortedWith(compareByDescending<NexusFleetRow> { it.badness() }.thenByDescending { it.heapPercent ?: -1 })
}

/** A node that answered a roll call, and how long after the call its answer arrived. */
data class NexusRollCallAnswer(val nodeNum: Int, val name: String, val delayMs: Long)

/** A node that answered an earlier roll call but not this one. */
data class NexusRollCallAbsence(val nodeNum: Int, val name: String, val lastAnswer: Long)

/** The newest roll call aimed at one target: who answered, and who answered before but stayed silent now. */
data class NexusRollCall(
    val sentAt: Long,
    val answered: List<NexusRollCallAnswer>,
    val silent: List<NexusRollCallAbsence>,
    /** How many earlier roll calls the silent list was compared against. */
    val earlierCalls: Int,
)

/**
 * The newest `VERSION` request aimed at [target] read as a roll call. The delay is the phone's own clock: from when the
 * request was stored to when each answer was stored, so it includes every hop and the firmware's own wait.
 *
 * "Silent" only knows the earlier roll calls still in the log; a node that never answered one is not listed.
 */
fun nexusRollCall(exchanges: List<NexusExchange>, target: NexusTarget): NexusRollCall? {
    val calls = exchanges.filter { it.target == target && NexusQuery.VERSION.matches(it.command) }
    val newest = calls.firstOrNull() ?: return null
    val answered =
        newest.answers
            .map { answer ->
                val first = answer.replies.minOfOrNull { it.time } ?: newest.sentAt
                NexusRollCallAnswer(answer.senderNum, answer.senderName, (first - newest.sentAt).coerceAtLeast(0))
            }
            .sortedBy { it.delayMs }
    val present = answered.map { it.nodeNum }.toSet()
    val silent =
        calls
            .drop(1)
            .flatMap { call -> call.answers.map { it to call } }
            .filter { it.first.senderNum !in present }
            .distinctBy { it.first.senderNum }
            .map { (answer, call) ->
                NexusRollCallAbsence(
                    answer.senderNum,
                    answer.senderName,
                    answer.replies.maxOfOrNull { it.time } ?: call.sentAt,
                )
            }
    return NexusRollCall(newest.sentAt, answered, silent, earlierCalls = calls.size - 1)
}
