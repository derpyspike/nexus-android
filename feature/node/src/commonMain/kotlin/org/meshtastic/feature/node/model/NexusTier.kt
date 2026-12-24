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
enum class NexusTierProtocol(val defaultSyncword: Int, val carriesMeshtastic: Boolean, val carriesMeshCore: Boolean) {
    MESHTASTIC(0x2B, true, false),
    RNODE(0x12, false, false),
    MESHCORE(0x12, false, true),
    DOUBLESHARED(0x12, false, true),
    TRIPLESHARED(0x1B, true, true),
}

/**
 * One detector of the table: the main one or a side. [codingRate] and [powerDbm] are OxiMesh's per-tier `CR` and `PWR`;
 * null is the node's own LoRa setting.
 */
data class NexusTierDetector(
    val spreadingFactor: Int,
    val protocol: NexusTierProtocol?,
    val syncword: Int,
    val codingRate: Int? = null,
    val powerDbm: Int? = null,
) {
    /** The firmware printed a protocol this app has no name for (`NONE` on an empty main). */
    val carriesMeshtastic: Boolean
        get() = protocol?.carriesMeshtastic == true

    val carriesMeshCore: Boolean
        get() = protocol?.carriesMeshCore == true
}

/** How relays cross between two tiers: heard on one and sent on the other, or heard on either and sent on both. */
enum class NexusTierRelayMode {
    SPLIT,
    BRIDGE,
}

/** The two networks OxiMesh relays between tiers, by the short name its commands and its status use. */
enum class NexusTierNetwork(val word: String) {
    MESHTASTIC("MT"),
    MESHCORE("MC"),
}

/** One `MT SPLIT 6-7` line. [active] is false when the table no longer has both tiers, so it does nothing. */
data class NexusTierRelay(val mode: NexusTierRelayMode, val lowSf: Int, val highSf: Int, val active: Boolean)

/**
 * A node's `TIER STATUS`. [txSlot] is the side Meshtastic transmits on, 1 to 3, or 0 for none. [verdict] is what the
 * firmware's own validation said: `OK` or the reason it rejects the table; null while the table is off.
 *
 * The rest is OxiMesh's: [extended] says the node prints its table over several lines, as the versions with these
 * settings do. [meshCoreTx] is the tier MeshCore goes out on (0 the main one, 1 to 3 a side, null for automatic). [cut]
 * is set when the reply filled a whole message, so its last lines may be missing.
 */
data class NexusTierStatus(
    val enabled: Boolean,
    val main: NexusTierDetector,
    val sides: List<NexusTierDetector>,
    val txSlot: Int,
    val channelOverrides: Int,
    val verdict: String?,
    val txOnMain: Boolean = false,
    val meshCoreTx: Int? = null,
    val relays: Map<NexusTierNetwork, NexusTierRelay> = emptyMap(),
    val extended: Boolean = false,
    val cut: Boolean = false,
) {
    val valid: Boolean
        get() = verdict == null || verdict == VERDICT_OK

    /** The side numbers (1 to 3) Meshtastic may transmit on. */
    val meshtasticSides: List<Int>
        get() = sides.mapIndexedNotNull { index, side -> (index + 1).takeIf { side.carriesMeshtastic } }

    /** The tiers that carry [network], as (0 for main or the side number, detector). */
    fun tiersFor(network: NexusTierNetwork): List<Pair<Int, NexusTierDetector>> = (listOf(main) + sides)
        .mapIndexed { slot, detector -> slot to detector }
        .filter { (_, detector) ->
            when (network) {
                NexusTierNetwork.MESHTASTIC -> detector.carriesMeshtastic
                NexusTierNetwork.MESHCORE -> detector.carriesMeshCore
            }
        }
}

/** One per-channel override of the Meshtastic TX side, as `TIER TXCHANNEL` lists it. */
data class NexusTierChannelOverride(val channel: Int, val name: String, val spreadingFactor: Int)

/** The channel list of a node. [total] is the node's own count, which is higher when the reply was cut. */
data class NexusTierOverrides(val total: Int, val entries: List<NexusTierChannelOverride>) {
    val unread: Int
        get() = (total - entries.size).coerceAtLeast(0)
}

/** What a node said about its tiers: a table, or that its radio has none. */
sealed interface NexusTierAnswer {
    data class Table(val status: NexusTierStatus) : NexusTierAnswer

    /** The radio is not an LR2021, so it has no side detectors. */
    data object NoRadio : NexusTierAnswer
}

/** One node's newest tier answer. */
data class NexusTierReading(val senderNum: Int, val senderName: String, val answer: NexusTierAnswer, val time: Long)

/** The presets the firmware ships. Each one also changes the LoRa settings five seconds after the reply. */
enum class NexusTierPreset(val command: String, val oxiMeshOnly: Boolean = false) {
    MADRID("TIER MADRID"),
    CATALONIA("TIER CAT"),
    EU868("TIER EU868"),
    MADTEST1("TIER MADTEST1", oxiMeshOnly = true),
    MADTEST2("TIER MADTEST2", oxiMeshOnly = true),
    MADTEST3("TIER MADTEST3", oxiMeshOnly = true),
    MADTEST4("TIER MADTEST4", oxiMeshOnly = true),
}

const val NEXUS_TIER_MIN_SF = 5
const val NEXUS_TIER_MAX_SF = 12
const val NEXUS_TIER_MAX_SIDES = 3
const val NEXUS_TIER_MAX_SPREAD = 4
val NEXUS_TIER_POWERS = -9..31

/** The coding rates OxiMesh takes for a tier; there is no 11. */
val NEXUS_TIER_CODING_RATES = listOf(5, 6, 7, 8, 9, 10, 12, 13, 14)

/** The firmware cuts a one-message reply at this many bytes without a mark. */
private const val MAX_REPLY_BYTES = 199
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

private val DETECTOR = Regex("""SF(\d{1,2})/([A-Z]+):0x([0-9A-Fa-f]{1,2})(?:/CR(\d{1,2}))?(?:/(-?\d{1,2})dBm)?""")
private val STATUS = Regex("""^(ON|OFF) main=(\S+) sides=(\d+) tx=(\d+) txch=(\d+)((?: \| \d+:\S+)*)(?: \[(.+)])?$""")
private val SIDE = Regex("""\| (\d+):(\S+)""")
private val OVERRIDES = Regex("""^TXCHANNEL (\d+)(?: \| (.*))?$""")

// The several-line shape of OxiMesh, one pattern per line.
private val LINES_STATE = Regex("""^(ON|OFF)(?: \[(.+)])?$""")
private val LINES_MAIN = Regex("""^main=(\S+)$""")
private val LINES_COUNTS = Regex("""^sides=(\d+) tx=(main|\d+)(?: mctx=(main|\d+))? txch=(\d+)$""")
private val LINES_SIDE = Regex("""^\d+:(\S+)$""")
private val LINES_RELAY = Regex("""^(MT|MC) (SPLIT|BRIDGE) (\d{1,2})-(\d{1,2})(\(no tier\))?$""")
private const val MAIN_WORD = "main"
private val OVERRIDE = Regex("""^ch(\d+)\((.*)\)=SF(\d{1,2})$""")

/** The reply from its `TIER:` label on, line by line; empty when it has no such label. */
private fun tierLines(reply: String): List<String> = reply
    .lines()
    .map { it.trim().withoutStatusMark().withNexusTag() }
    .dropWhile { !it.startsWith(TIER_LABEL) }
    .mapIndexed { index, line -> if (index == 0) line.removePrefix(TIER_LABEL).trim() else line }
    .filter { it.isNotEmpty() }

@Suppress("MagicNumber") // Group numbers of DETECTOR.
private fun detector(text: String): NexusTierDetector? {
    val groups = DETECTOR.matchEntire(text)?.groupValues ?: return null
    return NexusTierDetector(
        spreadingFactor = groups[1].toInt(),
        protocol = NexusTierProtocol.entries.firstOrNull { it.name == groups[2] },
        syncword = groups[3].toInt(HEX_RADIX),
        codingRate = groups[4].toIntOrNull(),
        powerDbm = groups[5].toIntOrNull(),
    )
}

/** The relay lines after the sides. A line that was cut in the middle does not read as one and is left out. */
private fun relays(lines: List<String>): Map<NexusTierNetwork, NexusTierRelay> = lines
    .mapNotNull { LINES_RELAY.matchEntire(it)?.groupValues }
    .associate { groups -> NexusTierNetwork.entries.first { it.word == groups[1] } to relay(groups) }
    .filterValues { relay -> listOf(relay.lowSf, relay.highSf).all { it in NEXUS_TIER_MIN_SF..NEXUS_TIER_MAX_SF } }

@Suppress("MagicNumber") // Group numbers of LINES_RELAY.
private fun relay(groups: List<String>) =
    NexusTierRelay(
        mode = NexusTierRelayMode.valueOf(groups[2]),
        lowSf = groups[3].toInt(),
        highSf = groups[4].toInt(),
        active = groups[5].isEmpty(),
    )

/** The table as OxiMesh prints it: state and verdict, main, counts, one line per side, one per relay. */
@Suppress("ReturnCount", "MagicNumber") // Group numbers of LINES_COUNTS.
private fun parseTierTableLines(lines: List<String>, cut: Boolean): NexusTierStatus? {
    val (state, verdict) = lines.getOrNull(0)?.let { LINES_STATE.matchEntire(it) }?.destructured ?: return null
    val main = lines.getOrNull(1)?.let { LINES_MAIN.matchEntire(it) }?.let { detector(it.groupValues[1]) }
    val counts = lines.getOrNull(2)?.let { LINES_COUNTS.matchEntire(it) }?.groupValues
    if (main == null || counts == null) return null
    val tx = counts[2]
    val meshCoreTx = counts[3]
    val rest = lines.drop(HEAD_LINES)
    val sides = rest.mapNotNull { LINES_SIDE.matchEntire(it) }.mapNotNull { detector(it.groupValues[1]) }
    if (sides.size != counts[1].toInt()) return null
    return NexusTierStatus(
        enabled = state == "ON",
        main = main,
        sides = sides,
        txSlot = tx.toIntOrNull() ?: 0,
        channelOverrides = counts[4].toInt(),
        verdict = verdict.ifEmpty { null },
        txOnMain = tx == MAIN_WORD,
        meshCoreTx = if (meshCoreTx == MAIN_WORD) 0 else meshCoreTx.toIntOrNull(),
        relays = relays(rest),
        extended = true,
        cut = cut,
    )
}

private const val HEAD_LINES = 3

/** Whether a reply is as long as one message can be, so the firmware may have dropped its end. */
private fun fillsMessage(reply: String): Boolean = reply.encodeToByteArray().size >= MAX_REPLY_BYTES

/**
 * The table in a `TIER STATUS` reply, or null for anything else. Two shapes are accepted: Nexus's one line, `JT TIER:
 * ON main=SF5/RNODE:0x12 sides=3 tx=2 txch=0 | 1:SF6/MESHTASTIC:0x2B | ... [OK]`, and OxiMesh's several lines. A reply
 * whose side list does not match its own `sides=` count was cut short and is not read.
 */
@Suppress("ReturnCount")
fun parseNexusTierStatus(reply: String): NexusTierAnswer? {
    val lines = tierLines(reply)
    val line = lines.firstOrNull() ?: return null
    if (line == NO_RADIO) return NexusTierAnswer.NoRadio
    parseTierTableLines(lines, cut = fillsMessage(reply))?.let {
        return NexusTierAnswer.Table(it)
    }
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
 * The per-channel overrides in a `TIER TXCHANNEL` reply, or null for anything else. Nexus writes them on one line (`JT
 * TIER: TXCHANNEL 2 | ch1(Madrid)=SF7, ch3(?)=SF6`), OxiMesh one per line. Entries that do not read as an override are
 * not guessed: they show up as [NexusTierOverrides.unread].
 */
fun parseNexusTierOverrides(reply: String): NexusTierOverrides? {
    val lines = tierLines(reply)
    val match = lines.firstOrNull()?.let { OVERRIDES.matchEntire(it) } ?: return null
    val entries =
        (match.groupValues[2].split(", ") + lines.drop(1))
            .mapNotNull { OVERRIDE.matchEntire(it.trim()) }
            .map {
                val (channel, name, sf) = it.destructured
                NexusTierChannelOverride(channel.toInt(), name, sf.toInt())
            }
    return NexusTierOverrides(total = match.groupValues[1].toInt(), entries = entries)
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
fun nexusTierOverrides(exchanges: List<NexusExchange>, target: NexusTarget): NexusTierOverrides? =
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

    /** Writes the vault. Not `TIER SAVE`: OxiMesh answers that one without saving, and Nexus takes both. */
    const val SAVE = "SAVE"
    const val OFF = "TIER OFF"
    const val CLEAR = "TIER CLEAR"

    fun main(protocol: NexusTierProtocol, syncword: Int) = "TIER MAIN ${protocol.name} ${formatNexusSyncword(syncword)}"

    fun side(slot: Int, spreadingFactor: Int, protocol: NexusTierProtocol, syncword: Int) =
        "TIER SIDE $slot $spreadingFactor ${protocol.name} ${formatNexusSyncword(syncword)}"

    fun sideOff(slot: Int) = "TIER SIDE $slot OFF"

    /** Meshtastic transmits on side [slot] (1 to 3). */
    fun tx(slot: Int) = "TIER TX $slot"

    /** Meshtastic transmits on the main tier. OxiMesh only, like everything below but [txChannel]. */
    const val TX_MAIN = "TIER TX MAIN"

    /** A tier as the commands name it: [slot] 0 is the main one. */
    private fun tier(slot: Int) = if (slot == 0) "MAIN" else slot.toString()

    /** The tier MeshCore goes out on; null lets the firmware choose. */
    fun meshCoreTx(slot: Int?) = "TIER MCTX ${slot?.let(::tier) ?: "AUTO"}"

    /** The coding rate of everything sent on a tier; null for the node's own. */
    fun codingRate(slot: Int, rate: Int?) = "TIER CR ${tier(slot)} ${rate ?: "OFF"}"

    /** The power of everything sent on a tier; null for the node's own. */
    fun power(slot: Int, dbm: Int?) = "TIER PWR ${tier(slot)} ${dbm ?: "OFF"}"

    /** Relays of [network] between the tiers on two spreading factors. */
    fun relay(network: NexusTierNetwork, mode: NexusTierRelayMode, firstSf: Int, secondSf: Int) =
        "TIER ${mode.name} ${network.word} $firstSf $secondSf"

    fun relayOff(network: NexusTierNetwork) = "TIER SPLIT ${network.word} OFF"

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
