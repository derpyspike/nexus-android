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

/** A stored macro: its name and the command (or `;`-separated commands) it runs. */
data class NexusMacro(val name: String, val command: String)

/**
 * A scheduled job: its slot, how it is timed (`PER` seconds, `SCH` second of the UTC day, `AT` unix time), its command.
 */
data class NexusCronJob(val slot: Int, val mode: String, val value: Long, val command: String)

const val MACRO_SLOTS = 4
const val MACRO_NAME_MAX = 11
const val MACRO_COMMAND_MAX = 127
const val CRON_SLOTS = 8
const val CRON_COMMAND_MAX = 63
const val CRON_MIN_PERIOD_SECONDS = 60L
private const val SECONDS_PER_HOUR = 3600
private const val SECONDS_PER_MINUTE = 60
private const val HOURS_PER_DAY = 24

private const val CRON_SLOT = 1
private const val CRON_MODE = 2
private const val CRON_VALUE = 3
private const val CRON_COMMAND = 4

/** The firmware keeps a period in milliseconds in a signed 32-bit number. */
private const val CRON_MAX_PERIOD_SECONDS = Int.MAX_VALUE / 1000L
private val MACRO_ROW = Regex("^(\\S{1,$MACRO_NAME_MAX}): (.+)$")
private val CRON_ROW = Regex("^\\[([0-7])] (PER|SCH|AT):(\\d+) -> (.+)$")

/** The macros of a `MACRO LIST` answer. Pass only the paged lines: the unpaged acknowledgement looks like a row. */
fun parseMacroList(pagedLines: List<String>): List<NexusMacro> = pagedLines.mapNotNull { line ->
    MACRO_ROW.matchEntire(line)?.destructured?.let { (name, command) -> NexusMacro(name, command) }
}

/** The jobs of a `CRON LIST` answer. */
fun parseCronList(pagedLines: List<String>): List<NexusCronJob> = pagedLines.mapNotNull { line ->
    CRON_ROW.matchEntire(line)?.groupValues?.let { part ->
        part[CRON_VALUE].toLongOrNull()?.let {
            NexusCronJob(part[CRON_SLOT].toInt(), part[CRON_MODE], it, part[CRON_COMMAND])
        }
    }
}

private fun String.isSingleLine() = none { it == '\n' || it == '\r' }

private fun utf8Length(text: String) = text.encodeToByteArray().size

/** `MACRO SET` for a name and command the firmware will store, or null when it would refuse or cut them. */
fun macroSetCommand(name: String, command: String): String? {
    val cleanName = name.trim()
    val cleanCommand = command.trim()
    val nameOk = cleanName.isNotEmpty() && utf8Length(cleanName) <= MACRO_NAME_MAX && cleanName.none(Char::isWhitespace)
    val commandOk =
        cleanCommand.isNotEmpty() && utf8Length(cleanCommand) <= MACRO_COMMAND_MAX && cleanCommand.isSingleLine()
    return if (nameOk && commandOk) "MACRO SET $cleanName $cleanCommand" else null
}

/** How a new cron job is timed. */
enum class NexusCronMode {
    /** Every N seconds, at least sixty. */
    PERIOD,

    /** Every day at HH:MM UTC. */
    DAILY,

    /** Once, at a unix time in the future. */
    ONCE,
}

/**
 * `CRON ADD` for a job the firmware will accept, or null. [value] is seconds for [NexusCronMode.PERIOD], `HH:MM` for
 * [NexusCronMode.DAILY] and a unix time after [nowSeconds] for [NexusCronMode.ONCE].
 */
fun cronAddCommand(mode: NexusCronMode, value: String, command: String, nowSeconds: Long): String? {
    val cleanCommand = command.trim()
    if (cleanCommand.isEmpty() || utf8Length(cleanCommand) > CRON_COMMAND_MAX || !cleanCommand.isSingleLine()) {
        return null
    }
    val timing =
        when (mode) {
            NexusCronMode.PERIOD ->
                value
                    .trim()
                    .toLongOrNull()
                    ?.takeIf { it in CRON_MIN_PERIOD_SECONDS..CRON_MAX_PERIOD_SECONDS }
                    ?.let {
                        "PER $it"
                    }

            NexusCronMode.DAILY -> {
                val parts = value.trim().split(':')
                val hour = parts.getOrNull(0)?.toIntOrNull()
                val minute = parts.getOrNull(1)?.toIntOrNull()
                if (parts.size == 2 && hour in 0 until HOURS_PER_DAY && minute in 0 until SECONDS_PER_MINUTE) {
                    "SCH $hour:${minute.toString().padStart(2, '0')}"
                } else {
                    null
                }
            }

            NexusCronMode.ONCE -> value.trim().toLongOrNull()?.takeIf { it > nowSeconds }?.let { "AT $it" }
        }
    return timing?.let { "CRON ADD $it $cleanCommand" }
}

/** The time of day of a daily (`SCH`) job as `HH:MM`, in UTC. */
fun NexusCronJob.dailyTime(): String {
    val hour = value / SECONDS_PER_HOUR
    val minute = value % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    return "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
}
