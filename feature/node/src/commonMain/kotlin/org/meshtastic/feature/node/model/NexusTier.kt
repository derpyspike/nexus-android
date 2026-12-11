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

package org.meshtastic.feature.node.model

/**
 * What a TIER detector carries, by the firmware's own words (`tierProtocolName`). [defaultSyncword] is what the
 * firmware's presets use for it; the hybrid `0x1B` hears both `0x2B` and `0x12`.
 */
@Suppress("MagicNumber") // Syncwords are the radio's wire values.
enum class NexusTierProtocol(val defaultSyncword: Int, val carriesMeshtastic: Boolean) {
    MESHTASTIC(0x2B, true),
    RNODE(0x12, false),
    MESHCORE(0x12, false),
    DOUBLESHARED(0x12, false),
    TRIPLESHARED(0x1B, true),
}

/** One detector of the table: the main one or a side. */
data class NexusTierDetector(val spreadingFactor: Int, val protocol: NexusTierProtocol?, val syncword: Int) {
    /** The firmware printed a protocol this app has no name for (`NONE` on an empty main). */
    val carriesMeshtastic: Boolean
        get() = protocol?.carriesMeshtastic == true
}

/**
 * A node's `TIER STATUS`. [txSlot] is the side Meshtastic transmits on, 1 to 3, or 0 for none. [verdict] is what the
 * firmware's own validation said: `OK` or the reason it rejects the table; null while the table is off.
 */
data class NexusTierStatus(
    val enabled: Boolean,
    val main: NexusTierDetector,
    val sides: List<NexusTierDetector>,
    val txSlot: Int,
    val channelOverrides: Int,
    val verdict: String?,
) {
    val valid: Boolean
        get() = verdict == null || verdict == VERDICT_OK

    /** The side numbers (1 to 3) Meshtastic may transmit on. */
    val meshtasticSides: List<Int>
        get() = sides.mapIndexedNotNull { index, side -> (index + 1).takeIf { side.carriesMeshtastic } }
}

/** One per-channel override of the Meshtastic TX side, as `TIER TXCHANNEL` lists it. */
data class NexusTierChannelOverride(val channel: Int, val name: String, val spreadingFactor: Int)

/** What a node said about its tiers: a table, or that its radio has none. */
sealed interface NexusTierAnswer {
    data class Table(val status: NexusTierStatus) : NexusTierAnswer

    /** The radio is not an LR2021, so it has no side detectors. */
    data object NoRadio : NexusTierAnswer
}

/** One node's newest tier answer. */
data class NexusTierReading(val senderNum: Int, val senderName: String, val answer: NexusTierAnswer, val time: Long)

/** The presets the firmware ships. Each one also changes the LoRa settings five seconds after the reply. */
enum class NexusTierPreset(val command: String) {
    MADRID("TIER MADRID"),
    CATALONIA("TIER CAT"),
    EU868("TIER EU868"),
}

const val NEXUS_TIER_MIN_SF = 5
const val NEXUS_TIER_MAX_SF = 12
const val NEXUS_TIER_MAX_SIDES = 3
const val NEXUS_TIER_MAX_SPREAD = 4
private const val VERDICT_OK = "OK"
private const val TIER_LABEL = "JT TIER:"
private const val NO_RADIO = "LR2021 interface unavailable"
private const val HEX_RADIX = 16
private const val MAX_SYNCWORD = 0xFF

// Groups of STATUS, in the order the firmware prints the fields.
private const val GROUP_MAIN = 2
private const val GROUP_COUNT = 3
private const val GROUP_TX = 4
private const val GROUP_OVERRIDES = 5
private const val GROUP_SIDES = 6
private const val GROUP_VERDICT = 7

private val DETECTOR = Regex("""SF(\d{1,2})/([A-Z]+):0x([0-9A-Fa-f]{1,2})""")
private val STATUS = Regex("""^(ON|OFF) main=(\S+) sides=(\d+) tx=(\d+) txch=(\d+)((?: \| \d+:\S+)*)(?: \[(.+)])?$""")
private val SIDE = Regex("""\| (\d+):(\S+)""")
private val OVERRIDES = Regex("""^TXCHANNEL (\d+)(?: \| (.*))?$""")
private val OVERRIDE = Regex("""^ch(\d+)\((.*)\)=SF(\d{1,2})$""")

private fun tierLine(reply: String): String? = reply
    .lineSequence()
    .map { it.trim().withoutStatusMark().withNexusTag() }
    .firstOrNull { it.startsWith(TIER_LABEL) }
    ?.removePrefix(TIER_LABEL)
    ?.trim()

private fun detector(text: String): NexusTierDetector? {
    val match = DETECTOR.matchEntire(text) ?: return null
    val (sf, protocol, syncword) = match.destructured
    return NexusTierDetector(
        spreadingFactor = sf.toInt(),
        protocol = NexusTierProtocol.entries.firstOrNull { it.name == protocol },
        syncword = syncword.toInt(HEX_RADIX),
    )
}

/**
 * The table in a `TIER STATUS` reply, or null for anything else. One shape is accepted, the one the firmware prints:
 * `JT TIER: ON main=SF5/RNODE:0x12 sides=3 tx=2 txch=0 | 1:SF6/MESHTASTIC:0x2B | ... [OK]`. A reply whose side list
 * does not match its own `sides=` count was cut short and is not read.
 */
@Suppress("ReturnCount")
fun parseNexusTierStatus(reply: String): NexusTierAnswer? {
    val line = tierLine(reply) ?: return null
    if (line == NO_RADIO) return NexusTierAnswer.NoRadio
    val match = STATUS.matchEntire(line) ?: return null
    val groups = match.groupValues
    val main = detector(groups[GROUP_MAIN]) ?: return null
    val sides = SIDE.findAll(groups[GROUP_SIDES]).map { detector(it.groupValues[2]) }.toList()
    if (sides.any { it == null } || sides.size != groups[GROUP_COUNT].toInt()) return null
    return NexusTierAnswer.Table(
        NexusTierStatus(
            enabled = groups[1] == "ON",
            main = main,
            sides = sides.filterNotNull(),
            txSlot = groups[GROUP_TX].toInt(),
            channelOverrides = groups[GROUP_OVERRIDES].toInt(),
            verdict = groups[GROUP_VERDICT].ifEmpty { null },
        ),
    )
}

/**
 * The per-channel overrides in a `TIER TXCHANNEL` reply (`JT TIER: TXCHANNEL 2 | ch1(Madrid)=SF7, ch3(?)=SF6`), or null
 * for anything else. Entries that do not read as an override are left out rather than guessed.
 */
fun parseNexusTierOverrides(reply: String): List<NexusTierChannelOverride>? {
    val match = tierLine(reply)?.let { OVERRIDES.matchEntire(it) } ?: return null
    return match.groupValues[2]
        .split(", ")
        .mapNotNull { OVERRIDE.matchEntire(it.trim()) }
        .map {
            val (channel, name, sf) = it.destructured
            NexusTierChannelOverride(channel.toInt(), name, sf.toInt())
        }
}

/** The `TIER` commands aimed at [target] with whatever came back, newest first. */
fun nexusTierExchanges(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusExchange> = exchanges.filter {
    it.target == target && it.command.substringBefore(' ').uppercase() == "TIER"
}

/** The newest table (or "no such radio") each node reported in answer to commands aimed at [target]. */
fun nexusTierReadings(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusTierReading> =
    nexusTierExchanges(exchanges, target)
        .asSequence()
        .flatMap { it.replies }
        .mapNotNull { reply ->
            parseNexusTierStatus(reply.body)?.let {
                NexusTierReading(reply.senderNum, reply.senderName, it, reply.time)
            }
        }
        .sortedByDescending { it.time }
        .distinctBy { it.senderNum }
        .toList()

/** The newest per-channel override list one of the nodes reported for [target], or null when none did. */
fun nexusTierOverrides(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusTierChannelOverride>? =
    nexusTierExchanges(exchanges, target)
        .asSequence()
        .flatMap { it.replies }
        .sortedByDescending { it.time }
        .firstNotNullOfOrNull { parseNexusTierOverrides(it.body) }

/** A syncword as the firmware wants it: `0x2B`. */
fun formatNexusSyncword(syncword: Int): String = "0x" + syncword.toString(HEX_RADIX).uppercase().padStart(2, '0')

/** A typed syncword (`2B`, `0x2b`), or null when it is not one byte above zero. */
fun parseNexusSyncword(text: String): Int? =
    text.trim().removePrefix("0x").removePrefix("0X").toIntOrNull(HEX_RADIX)?.takeIf { it in 1..MAX_SYNCWORD }

/** The text of each `TIER` command. The firmware checks everything again; these only write it the way it reads. */
object NexusTierCommands {
    const val STATUS = "TIER STATUS"
    const val OVERRIDES = "TIER TXCHANNEL"
    const val APPLY = "TIER APPLY"
    const val SAVE = "TIER SAVE"
    const val OFF = "TIER OFF"
    const val CLEAR = "TIER CLEAR"

    fun main(protocol: NexusTierProtocol, syncword: Int) = "TIER MAIN ${protocol.name} ${formatNexusSyncword(syncword)}"

    fun side(slot: Int, spreadingFactor: Int, protocol: NexusTierProtocol, syncword: Int) =
        "TIER SIDE $slot $spreadingFactor ${protocol.name} ${formatNexusSyncword(syncword)}"

    fun sideOff(slot: Int) = "TIER SIDE $slot OFF"

    /** Meshtastic transmits on side [slot] (1 to 3). */
    fun tx(slot: Int) = "TIER TX $slot"

    /** Meshtastic on [channel] (an index or a name) goes out on side [side]; null clears the channel's override. */
    fun txChannel(channel: String, side: Int?) = "TIER TXCHANNEL ${channel.trim()} ${side ?: "OFF"}"
}

/** Why the firmware would refuse a side, as far as the app can tell from the last table it read. */
enum class NexusTierSideProblem {
    /** Sides are added in order: slot 3 needs slots 1 and 2. */
    OUT_OF_ORDER,

    /** The side's SF is not above the main SF. */
    NOT_ABOVE_MAIN,

    /** Another side already listens on that SF. */
    DUPLICATE,

    /** More than four SFs between the main and the highest side. */
    SPREAD,
}

/**
 * What is wrong with putting [spreadingFactor] on side [slot] of [status], or null when the firmware's own rules that
 * the app knows are met. The firmware has more (bandwidth and detection limits) and has the last word.
 */
@Suppress("ReturnCount")
fun nexusTierSideProblem(status: NexusTierStatus, slot: Int, spreadingFactor: Int): NexusTierSideProblem? {
    val mainSf = status.main.spreadingFactor
    if (slot > status.sides.size + 1) return NexusTierSideProblem.OUT_OF_ORDER
    if (spreadingFactor <= mainSf) return NexusTierSideProblem.NOT_ABOVE_MAIN
    val others = status.sides.filterIndexed { index, _ -> index != slot - 1 }.map { it.spreadingFactor }
    if (spreadingFactor in others) return NexusTierSideProblem.DUPLICATE
    if ((others + spreadingFactor).max() - mainSf > NEXUS_TIER_MAX_SPREAD) return NexusTierSideProblem.SPREAD
    return null
}
