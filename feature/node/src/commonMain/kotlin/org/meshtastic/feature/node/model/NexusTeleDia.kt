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

/**
 * The series a Nexus node can sample for its daily telemetry, in the firmware's own order (`NAMES` in
 * `NexusTeleDia.cpp`). [command] is the word the `TELEDIA` command takes. [needsThreeChannels] marks the series that
 * read the second or third channel of an INA3221.
 */
enum class NexusTeleDiaSeries(val command: String, val needsThreeChannels: Boolean = false) {
    TEMP("TEMP"),
    INA("INA"),
    CHUTIL("CHUTIL"),
    AIRTIME("AIRTIME"),
    VOLT("VOLT"),
    INA2("INA2", true),
    INA3("INA3", true),
    VOLT2("VOLT2", true),
    VOLT3("VOLT3", true),
    MWH1("MWH1"),
    MWH2("MWH2", true),
    MWH3("MWH3", true),
    ;

    companion object {
        fun fromCommand(word: String): NexusTeleDiaSeries? = entries.firstOrNull { it.command.equals(word, true) }
    }
}

/** Where the node takes its temperature from, or why it cannot sample at all. */
enum class NexusTeleDiaSource {
    SENSOR,
    CHIP,
    NO_PSRAM,
}

/** One series that is on: its interval in minutes and, when the status counted them, today's samples. */
data class NexusTeleDiaInterval(val series: NexusTeleDiaSeries, val minutes: Int, val todaySamples: Int?)

/**
 * A node's `TELEDIA` status. The firmware's reply is longer than the 200 bytes a Nexus reply can carry, so its tail is
 * often missing: every field after the series list is null when it did not arrive, and [complete] says whether the last
 * field (the part counters) came through.
 */
data class NexusTeleDiaStatus(
    val enabled: Boolean,
    val intervals: List<NexusTeleDiaInterval>,
    val source: NexusTeleDiaSource?,
    /** When this node sends, minutes after local midnight: the set time plus its own 0-19 minute offset. */
    val sendMinute: Int?,
    val repeat: Boolean?,
    val privatePort: Boolean?,
    val clockSet: Boolean?,
    val lastSend: String?,
    val partsSent: Long?,
    val partsReceived: Long?,
) {
    val complete: Boolean
        get() = partsReceived != null

    fun interval(series: NexusTeleDiaSeries): NexusTeleDiaInterval? = intervals.firstOrNull { it.series == series }
}

/** What a node said about its daily telemetry. */
sealed interface NexusTeleDiaAnswer {
    data class Status(val status: NexusTeleDiaStatus) : NexusTeleDiaAnswer

    /**
     * The firmware was built without sampling (not an ESP32 with PSRAM); it still relays and logs other nodes' days.
     */
    data object NotInFirmware : NexusTeleDiaAnswer
}

/** One node's newest TELEDIA answer. */
data class NexusTeleDiaReading(
    val senderNum: Int,
    val senderName: String,
    val answer: NexusTeleDiaAnswer,
    val time: Long,
)

const val NEXUS_TELEDIA_MIN_INTERVAL = 1
const val NEXUS_TELEDIA_MAX_INTERVAL = 1440

/** Days a node keeps: `SEND <n>` takes 0 (today) to this. */
const val NEXUS_TELEDIA_MAX_DAYS_BACK = 7

/** Every node sends up to this many minutes after the set time, by its node number. */
const val NEXUS_TELEDIA_SPREAD_MINUTES = 20

private const val MINUTES_PER_HOUR = 60
private const val HOURS_PER_DAY = 24
private const val LABEL = "JT TELEDIA"
private const val NOT_IN_FIRMWARE = "not in this firmware"
private const val SEND_GROUP_REPEAT = 3
private const val SEND_GROUP_PORT = 4

private val HEAD = Regex("""^JT TELEDIA (ON|OFF): (.*)$""")
private const val LIST_END = " (min; today's samples in brackets)"
private val ENTRY = Regex("""^([A-Z0-9]+) (\d{1,4})(?: \((\d+)\))?$""")
private val SEND = Regex("""(?:^|; )send (\d{2}):(\d{2})( \(\+day before\))?(?:, port (TEXT|PRIVATE))?""")
private val CLOCK = Regex("""; clock (OK|NOT SET)""")
private val LAST_SEND = Regex("""; last send (.*?)(?:; parts tx|$)""")
private val PARTS = Regex("""; parts tx (\d+) rx (\d+)$""")

private fun teleDiaLine(reply: String): String? =
    reply.lineSequence().map { it.trim().withoutStatusMark().withNexusTag() }.firstOrNull { it.startsWith(LABEL) }

private fun parseInterval(entry: String): NexusTeleDiaInterval? =
    ENTRY.matchEntire(entry)?.destructured?.let { (name, minutes, count) ->
        NexusTeleDiaSeries.fromCommand(name)?.let { NexusTeleDiaInterval(it, minutes.toInt(), count.toIntOrNull()) }
    }

/** Every entry of the series list, or null when one of them does not read (the list was cut or is unknown). */
private fun parseIntervals(list: String): List<NexusTeleDiaInterval>? {
    if (list == "all OFF") return emptyList()
    val entries = list.split(", ").map(::parseInterval)
    return entries.filterNotNull().takeIf { it.size == entries.size }
}

/**
 * The status in a bare `TELEDIA` reply, or null for anything else (a reply to a change, a usage line). The shape the
 * firmware prints is `JT TELEDIA ON: TEMP 10 (52), CHUTIL 5 (104) (min; today's samples in brackets); temperature from
 * the sensor; send 03:07 (+day before), port TEXT; clock OK; last send daily: day -1, 812 B, 4 messages; parts tx 8 rx
 * 3`. The series list must be whole to be read; whatever follows it is read as far as it arrived.
 */
@Suppress("ReturnCount")
fun parseNexusTeleDiaStatus(reply: String): NexusTeleDiaAnswer? {
    val line = teleDiaLine(reply) ?: return null
    if (line.startsWith("$LABEL:") && NOT_IN_FIRMWARE in line) return NexusTeleDiaAnswer.NotInFirmware
    val head = HEAD.matchEntire(line) ?: return null
    val body = head.groupValues[2]
    val listEnd = body.indexOf(LIST_END)
    if (listEnd < 0) return null
    val intervals = parseIntervals(body.substring(0, listEnd)) ?: return null
    val rest = body.substring(listEnd + LIST_END.length)
    val send = SEND.find(rest)
    val parts = PARTS.find(rest)
    return NexusTeleDiaAnswer.Status(
        NexusTeleDiaStatus(
            enabled = head.groupValues[1] == "ON",
            intervals = intervals,
            source =
            when {
                rest.startsWith("; NO PSRAM") -> NexusTeleDiaSource.NO_PSRAM
                rest.startsWith("; temperature from the sensor") -> NexusTeleDiaSource.SENSOR
                rest.startsWith("; temperature from the chip") -> NexusTeleDiaSource.CHIP
                else -> null
            },
            sendMinute = send?.let { it.groupValues[1].toInt() * MINUTES_PER_HOUR + it.groupValues[2].toInt() },
            repeat = send?.let { it.groupValues[SEND_GROUP_REPEAT].isNotEmpty() },
            privatePort = send?.groupValues?.get(SEND_GROUP_PORT)?.ifEmpty { null }?.let { it == "PRIVATE" },
            clockSet = CLOCK.find(rest)?.let { it.groupValues[1] == "OK" },
            lastSend = LAST_SEND.find(rest)?.groupValues?.get(1)?.takeIf { parts != null },
            partsSent = parts?.groupValues?.get(1)?.toLongOrNull(),
            partsReceived = parts?.groupValues?.get(2)?.toLongOrNull(),
        ),
    )
}

/** The `TELEDIA` commands aimed at [target] with whatever came back, newest first. */
fun nexusTeleDiaExchanges(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusExchange> = exchanges.filter {
    it.target == target && it.command.substringBefore(' ').uppercase() == "TELEDIA"
}

/** The newest status (or "not in this firmware") each node reported in answer to commands aimed at [target]. */
fun nexusTeleDiaReadings(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusTeleDiaReading> =
    nexusTeleDiaExchanges(exchanges, target)
        .asSequence()
        .flatMap { it.replies }
        .mapNotNull { reply ->
            parseNexusTeleDiaStatus(reply.body)?.let {
                NexusTeleDiaReading(reply.senderNum, reply.senderName, it, reply.time)
            }
        }
        .sortedByDescending { it.time }
        .distinctBy { it.senderNum }
        .toList()

/** Minutes after midnight as `03:07`. */
fun formatNexusTeleDiaTime(minute: Int): String {
    val hours = (minute / MINUTES_PER_HOUR).toString().padStart(2, '0')
    val minutes = (minute % MINUTES_PER_HOUR).toString().padStart(2, '0')
    return "$hours:$minutes"
}

/** A typed send time (`3:00`, `03:07`, `22`) as minutes after midnight, or null when it is not a time of day. */
fun parseNexusTeleDiaTime(text: String): Int? {
    val parts = text.trim().split(':')
    val hours = parts[0].toIntOrNull()?.takeIf { it in 0 until HOURS_PER_DAY }
    val minutes = (parts.getOrNull(1) ?: "0").toIntOrNull()?.takeIf { it in 0 until MINUTES_PER_HOUR }
    return if (parts.size <= 2 && hours != null && minutes != null) hours * MINUTES_PER_HOUR + minutes else null
}

/** A typed interval in minutes, or null outside what the firmware takes. */
fun parseNexusTeleDiaInterval(text: String): Int? =
    text.trim().toIntOrNull()?.takeIf { it in NEXUS_TELEDIA_MIN_INTERVAL..NEXUS_TELEDIA_MAX_INTERVAL }

/**
 * The time a node was set to send at, worked back from the time it reports ([sendMinute] includes its offset of node
 * number mod 20).
 */
fun nexusTeleDiaBaseMinute(sendMinute: Int, nodeNum: Int): Int {
    val offset = (nodeNum.toUInt() % NEXUS_TELEDIA_SPREAD_MINUTES.toUInt()).toInt()
    val day = MINUTES_PER_HOUR * HOURS_PER_DAY
    return (sendMinute - offset + day) % day
}

/** The text of each `TELEDIA` command. The firmware checks everything again and saves every change at once. */
object NexusTeleDiaCommands {
    const val STATUS = "TELEDIA"
    const val OFF = "TELEDIA OFF"
    const val CLEAR = "TELEDIA CLEAR"

    /** Today so far and yesterday, as two messages. */
    const val SEND_RECENT = "TELEDIA SEND"

    /** [minutes] between samples of [series]; null turns the series off. */
    fun interval(series: NexusTeleDiaSeries, minutes: Int?) = "TELEDIA ${series.command} ${minutes ?: "OFF"}"

    fun time(minute: Int) = "TELEDIA TIME ${formatNexusTeleDiaTime(minute)}"

    fun repeat(on: Boolean) = "TELEDIA REPEAT ${if (on) "ON" else "OFF"}"

    fun port(private: Boolean) = "TELEDIA PORT ${if (private) "PRIVATE" else "TEXT"}"

    /** Only the day [daysBack] days ago (0 = today). */
    fun sendDay(daysBack: Int) = "TELEDIA SEND $daysBack"
}
