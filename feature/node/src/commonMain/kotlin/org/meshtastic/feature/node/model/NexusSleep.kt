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

/** The daily window a node sleeps through, as `hh:mm`. [zone] is `local`, or `UTC` on a node without a timezone. */
data class NexusSleepWindow(val start: String, val end: String, val zone: String)

/** What a node said about sleeping. */
sealed interface NexusSleepAnswer {
    data class BatterySleep(val on: Boolean) : NexusSleepAnswer

    /** [window] is null when the daily sleep is off. */
    data class Winter(val window: NexusSleepWindow?) : NexusSleepAnswer

    /** The board cannot sleep this deeply. */
    data object NotSupported : NexusSleepAnswer
}

/** The newest of each answer from one node. */
data class NexusSleepState(
    val batterySleep: Boolean? = null,
    val winter: NexusSleepAnswer.Winter? = null,
    val notSupported: Boolean = false,
)

private val BATTERY = Regex("""^OM BATSLEEP: (ON|OFF)$""")
private val WINTER_OFF = Regex("""^OM WINTER: OFF$""")
private val WINTER_ON = Regex("""^OM WINTER: sleeps (\d\d:\d\d)-(\d\d:\d\d) (local|UTC)$""")
private val NOT_HERE = Regex("""^OM (?:SDS|BATSLEEP|WINTER): not on this board$""")
private val CLOCK = Regex("""^([01]?\d|2[0-3]):([0-5]\d)$""")
private val SLEEP_WORDS = setOf("SDS", "BATSLEEP", "WINTER")

/** The answer in a `BATSLEEP`, `WINTER` or `SDS` reply, or null for anything else. */
fun parseNexusSleep(reply: String): NexusSleepAnswer? {
    val line = reply.withoutStatusMark().lineSequence().firstOrNull()?.trim().orEmpty()
    val window = WINTER_ON.matchEntire(line)?.destructured
    return when {
        NOT_HERE.matches(line) -> NexusSleepAnswer.NotSupported

        BATTERY.matches(line) -> NexusSleepAnswer.BatterySleep(line.endsWith("ON"))

        WINTER_OFF.matches(line) -> NexusSleepAnswer.Winter(null)

        window != null ->
            window.let { (start, end, zone) -> NexusSleepAnswer.Winter(NexusSleepWindow(start, end, zone)) }

        else -> null
    }
}

fun nexusSleepExchanges(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusExchange> = exchanges.filter {
    it.target == target && it.command.substringBefore(' ').uppercase() in SLEEP_WORDS
}

/** What the one node that answered said last, or null when none or several did. */
fun nexusSleepState(exchanges: List<NexusExchange>, target: NexusTarget): NexusSleepState? {
    val answers =
        nexusSleepExchanges(exchanges, target)
            .flatMap { it.replies }
            .sortedByDescending { it.time }
            .mapNotNull { reply -> parseNexusSleep(reply.body)?.let { reply.senderNum to it } }
    if (answers.map { it.first }.distinct().size != 1) return null
    val said = answers.map { it.second }
    return NexusSleepState(
        batterySleep = said.filterIsInstance<NexusSleepAnswer.BatterySleep>().firstOrNull()?.on,
        winter = said.filterIsInstance<NexusSleepAnswer.Winter>().firstOrNull(),
        notSupported = said.first() == NexusSleepAnswer.NotSupported,
    )
}

/** A typed time as `hh:mm`, or null when it is not one. */
fun nexusClockOrNull(input: String): String? =
    CLOCK.matchEntire(input.trim())?.destructured?.let { (hour, minute) -> "${hour.padStart(2, '0')}:$minute" }

object NexusSleepCommands {
    const val READ_BATTERY = "BATSLEEP"
    const val READ_WINTER = "WINTER"
    const val WINTER_OFF = "WINTER OFF"

    /** Until someone presses the node's button, unless the node has a time of its own set. */
    const val SLEEP = "SDS"
    private const val SECONDS_PER_MINUTE = 60

    fun sleep(minutes: Int) = "SDS ${minutes * SECONDS_PER_MINUTE}"

    fun batterySleep(on: Boolean) = if (on) "BATSLEEP ON" else "BATSLEEP OFF"

    fun winter(start: String, end: String) = "WINTER $start-$end"
}
