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
 * A node's `JENCORE STATUS`: the MeshCore side of the firmware (JenCore on Nexus, OxiCore on OxiMesh). [hybrid] is the
 * firmware's own text for the hybrid RX syncword (`ON (0x14B4)`, `OFF (...)`, or `N/A` on a radio without it). [bridge]
 * is whether MeshCore texts, DMs and nodes reach the Meshtastic app; null on Nexus, which has no such switch and always
 * bridges.
 */
data class JenCoreStatus(
    val enabled: Boolean,
    val relay: Boolean,
    val pathBytes: Int,
    val regionCount: Int,
    val advertLocalMinutes: Int,
    val advertFloodMinutes: Int,
    val hybrid: String,
    val received: Long,
    val duplicates: Long,
    val relayed: Long,
    val contacts: Int,
    val name: String,
    val traceAlert: Boolean,
    val blockTrace: Boolean,
    val blockPing: Boolean,
    val blockDiscovery: Boolean,
    val bridge: Boolean? = null,
) {
    /** Whether the hybrid syncword is on, or null when this radio has none to switch. */
    val hybridOn: Boolean?
        get() =
            when {
                hybrid.startsWith("ON") -> true
                hybrid.startsWith("OFF") -> false
                else -> null
            }
}

/** A node's `JENCORE REGION STATUS`: the region names it knows, which one scopes its own floods, and plain floods. */
data class JenCoreRegions(val names: List<String>, val home: String?, val unscoped: Boolean)

/** A node's `JENCORE IDENTITY`. */
data class JenCoreIdentity(val id: String, val nodeType: Int, val name: String, val publicKey: String)

/** A node's `JENCORE FLOODMAX`: the hop limits for general, unscoped and advert floods. */
data class JenCoreFloodLimits(val general: Int, val unscoped: Int, val advert: Int)

/** What an OxiMesh node's adverts say it is; `AUTO` follows the Meshtastic role. */
enum class JenCoreAdvertType {
    AUTO,
    COMPANION,
    REPEATER,
}

/** Whether an OxiMesh node's adverts name its firmware, and [firmware] as they would name it. */
data class JenCoreAdvertTag(val on: Boolean, val firmware: String?)

/** One node's newest answer of one kind. */
data class JenCoreReading<T>(val senderNum: Int, val senderName: String, val value: T, val time: Long)

const val JENCORE_MAX_REGIONS = 4
const val JENCORE_MAX_FLOOD = 64
const val JENCORE_MAX_ADVERT_MINUTES = 10_080
const val JENCORE_MAX_NAME_BYTES = 31
val JENCORE_PATH_SIZES = 1..3

/** Nexus and older OxiMesh say `JENCORE`, newer OxiMesh says `OXICORE`. */
private val LABEL = Regex("JT (?:JENCORE|OXICORE):")
private const val NONE = "none"

private val STATUS =
    Regex(
        """^(ON|OFF) relay=(ON|OFF) path=(\d)B reg=(\d+)\s+adv=(\d+)/(\d+)min hybrid=(.+?)(?: bridge=(ON|OFF))?\s+""" +
            """rx=(\d+) dup=(\d+) tx=(\d+) contacts=(\d+)\s+name=(.*) alert=(ON|OFF) block=t([01])p([01])d([01])""",
    )
private val REGIONS = Regex("""^regions=(\d+) home=(.+?) unscoped=(ON|OFF)(?: \| (.*))?$""")
private val IDENTITY = Regex("""^id=([0-9a-f]{8}) type=(\d+) name=(.*)\s+pub=([0-9a-f]{64})$""")
private val ADVERT_TYPE = Regex("""^AdvType = (AUTO|COMPANION|REPEATER)\b.*$""")
private val ADVERT_TAG = Regex("""^AdvTag = (ON|OFF)(?: \(0x[0-9A-Fa-f]+: (.+) in the adverts\))?$""")
private val FLOOD = Regex("""^flood_max=(\d+) unscoped=(\d+) advert=(\d+)$""")

/**
 * What follows the `JT JENCORE:` or `JT OXICORE:` label in [reply], over as many lines as the reply has, or null when
 * it has no such label.
 */
internal fun jenCoreText(reply: String): String? {
    val text = reply.withNexusTag()
    val label = LABEL.find(text) ?: return null
    return text.substring(label.range.last + 1).trim()
}

private fun on(text: String) = text == "ON"

/** The status in a `JENCORE STATUS` reply, or null for anything else. Only the shape the firmware prints is read. */
fun parseJenCoreStatus(reply: String): JenCoreStatus? {
    val groups = jenCoreText(reply)?.let { STATUS.find(it) }?.groupValues ?: return null
    var at = 1
    return JenCoreStatus(
        enabled = on(groups[at++]),
        relay = on(groups[at++]),
        pathBytes = groups[at++].toInt(),
        regionCount = groups[at++].toInt(),
        advertLocalMinutes = groups[at++].toInt(),
        advertFloodMinutes = groups[at++].toInt(),
        hybrid = groups[at++].trim(),
        bridge = groups[at++].ifEmpty { null }?.let(::on),
        received = groups[at++].toLong(),
        duplicates = groups[at++].toLong(),
        relayed = groups[at++].toLong(),
        contacts = groups[at++].toInt(),
        name = groups[at++],
        traceAlert = on(groups[at++]),
        blockTrace = groups[at++] == "1",
        blockPing = groups[at++] == "1",
        blockDiscovery = groups[at] == "1",
    )
}

/**
 * The regions in a `JENCORE REGION STATUS` reply (`regions=2 home=madrid unscoped=ON | *madrid, cat`), or null for
 * anything else. A reply whose list does not have as many names as its own count was cut short and is not read.
 */
@Suppress("ReturnCount", "MagicNumber") // The numbers are the pattern's groups.
fun parseJenCoreRegions(reply: String): JenCoreRegions? {
    val groups = jenCoreText(reply)?.let { REGIONS.matchEntire(it) }?.groupValues ?: return null
    val listed = groups[4].split(", ").map { it.trim() }.filter { it.isNotEmpty() }
    if (listed.size != groups[1].toInt()) return null
    val names = listed.map { it.removePrefix("*") }
    return JenCoreRegions(
        names = names,
        home = groups[2].takeIf { names.isNotEmpty() && it != NONE },
        unscoped = on(groups[3]),
    )
}

/** The identity in a `JENCORE IDENTITY` reply, or null for anything else. */
@Suppress("MagicNumber") // The numbers are the pattern's groups.
fun parseJenCoreIdentity(reply: String): JenCoreIdentity? {
    val groups = jenCoreText(reply)?.let { IDENTITY.matchEntire(it) }?.groupValues ?: return null
    return JenCoreIdentity(id = groups[1], nodeType = groups[2].toInt(), name = groups[3].trim(), publicKey = groups[4])
}

/** The hop limits in a `JENCORE FLOODMAX` reply, or null for anything else. */
@Suppress("MagicNumber") // The numbers are the pattern's groups.
fun parseJenCoreFloodLimits(reply: String): JenCoreFloodLimits? {
    val groups = jenCoreText(reply)?.let { FLOOD.matchEntire(it) }?.groupValues ?: return null
    return JenCoreFloodLimits(groups[1].toInt(), groups[2].toInt(), groups[3].toInt())
}

/** The advert type in a `JENCORE ADVTYPE` reply, or null for anything else. */
fun parseJenCoreAdvertType(reply: String): JenCoreAdvertType? =
    jenCoreText(reply)?.let { ADVERT_TYPE.matchEntire(it) }?.let { JenCoreAdvertType.valueOf(it.groupValues[1]) }

/** The firmware tag setting in a `JENCORE ADVTAG` reply, or null for anything else. */
fun parseJenCoreAdvertTag(reply: String): JenCoreAdvertTag? = jenCoreText(reply)
    ?.let { ADVERT_TAG.matchEntire(it) }
    ?.let { JenCoreAdvertTag(on(it.groupValues[1]), it.groupValues[2].ifEmpty { null }) }

private val JENCORE_WORDS = setOf("JENCORE", "JC", "OC", "MC", "JEN_CORE", "MESHCORE", "MCORE")

/** The `JENCORE` commands aimed at [target] with whatever came back, newest first. */
fun jenCoreExchanges(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusExchange> = exchanges.filter {
    it.target == target && it.command.substringBefore(' ').uppercase() in JENCORE_WORDS
}

/** The newest answer each node gave that [parse] reads, among the replies to commands aimed at [target]. */
fun <T : Any> jenCoreReadings(
    exchanges: List<NexusExchange>,
    target: NexusTarget,
    parse: (String) -> T?,
): List<JenCoreReading<T>> = jenCoreExchanges(exchanges, target)
    .asSequence()
    .flatMap { it.replies }
    .mapNotNull { reply ->
        parse(reply.body)?.let { JenCoreReading(reply.senderNum, reply.senderName, it, reply.time) }
    }
    .sortedByDescending { it.time }
    .distinctBy { it.senderNum }
    .toList()

/**
 * What to read again after [command] changed something, so the screen shows what the node now holds: the region list
 * after a region command, the hop limits after `FLOODMAX`, the status after everything else that the status carries.
 * Null for commands whose effect no reading shows (saving, adverts sent now, channels), for those whose own reply is
 * the reading (`ADVTYPE`, `ADVTAG`), and for the reads themselves.
 */
fun jenCoreRefreshFor(command: String): String? {
    val words = command.trim().uppercase().split(' ').filter { it.isNotEmpty() }
    val sub = words.getOrNull(1)
    return when {
        words.firstOrNull() != "JENCORE" -> null
        words.size == 2 && (sub == "ON" || sub == "OFF") -> JenCoreCommands.STATUS
        words.size < CHANGE_WORDS -> null
        sub in setOf("ADMIN", "GUEST", "READONLY") -> JenCoreAccessCommands.ACCESS
        sub == "ROOM" -> JenCoreAccessCommands.ROOM.takeIf { words[2] != "ADVERT" }
        sub == "REGION" -> JenCoreCommands.REGIONS.takeIf { words[2] != "STATUS" }
        sub == "FLOODMAX" -> JenCoreCommands.FLOOD
        sub in setOf("CHANNELS", "ADVTYPE", "ADVTAG") -> null
        sub == "ADVERT" -> JenCoreCommands.STATUS.takeIf { words[2] == "INTERVAL" }
        else -> JenCoreCommands.STATUS
    }
}

// A change has at least a subcommand and a value (`JENCORE RELAY ON`); `JENCORE ON` and `JENCORE OFF` are the
// exception.
private const val CHANGE_WORDS = 3

/** A region name the firmware takes: no spaces, no `#` (it adds that itself), not empty. */
fun jenCoreRegionNameOrNull(input: String): String? =
    input.trim().removePrefix("#").takeIf { it.isNotEmpty() && it.none { c -> c.isWhitespace() || c == '#' } }

/** An advert name the firmware takes: not empty and at most [JENCORE_MAX_NAME_BYTES] bytes of UTF-8. */
fun jenCoreAdvertNameOrNull(input: String): String? =
    input.trim().takeIf { it.isNotEmpty() && it.encodeToByteArray().size <= JENCORE_MAX_NAME_BYTES }

/** The text of each `JENCORE` command. The firmware checks everything again; these only write it the way it reads. */
@Suppress("TooManyFunctions")
object JenCoreCommands {
    const val STATUS = "JENCORE STATUS"
    const val IDENTITY = "JENCORE IDENTITY"
    const val REGIONS = "JENCORE REGION STATUS"
    const val FLOOD = "JENCORE FLOODMAX"
    const val STATS = "JENCORE STATS"
    const val ADVERT_TYPE = "JENCORE ADVTYPE"
    const val ADVERT_TAG = "JENCORE ADVTAG"
    const val REGIONS_OFF = "JENCORE REGION OFF"
    const val NAME_OFF = "JENCORE NAME OFF"
    const val CHANNELS_SEED = "JENCORE CHANNELS"

    /** Writes the vault, so what was changed survives a reboot. */
    const val SAVE = "SAVE"

    private fun onOff(on: Boolean) = if (on) "ON" else "OFF"

    fun enabled(on: Boolean) = "JENCORE ${onOff(on)}"

    fun relay(on: Boolean) = "JENCORE RELAY ${onOff(on)}"

    /** OxiMesh only, like [advertType] and [advertTag]. */
    fun bridge(on: Boolean) = "JENCORE BRIDGE ${onOff(on)}"

    fun advertType(type: JenCoreAdvertType) = "$ADVERT_TYPE ${type.name}"

    fun advertTag(on: Boolean) = "$ADVERT_TAG ${onOff(on)}"

    fun hybrid(on: Boolean) = "JENCORE HYBRID ${onOff(on)}"

    fun traceAlert(on: Boolean) = "JENCORE TRACEALERT ${onOff(on)}"

    /** [what] is `TRACE`, `PING` or `DISC`. */
    fun block(what: String, on: Boolean) = "JENCORE BLOCK $what ${onOff(on)}"

    fun pathSize(bytes: Int) = "JENCORE PATHSIZE $bytes"

    fun floodMax(limits: JenCoreFloodLimits) = "JENCORE FLOODMAX ${limits.general} ${limits.unscoped} ${limits.advert}"

    fun advertInterval(localMinutes: Int, floodMinutes: Int) = "JENCORE ADVERT INTERVAL $localMinutes $floodMinutes"

    fun advertNow(flood: Boolean) = if (flood) "JENCORE ADVERT" else "JENCORE ADVERT LOCAL"

    fun name(name: String) = "JENCORE NAME $name"

    fun regionAdd(name: String) = "JENCORE REGION ADD $name"

    fun regionDelete(name: String) = "JENCORE REGION DEL $name"

    fun regionHome(name: String) = "JENCORE REGION HOME $name"

    fun unscoped(on: Boolean) = "JENCORE REGION UNSCOPED ${onOff(on)}"

    /** Adds a `JC:` channel; a name starting with `#` is a hashtag channel whose key comes from the name. */
    fun channelAdd(name: String) = "JENCORE CHANNELS ADD ${name.trim()}"
}
