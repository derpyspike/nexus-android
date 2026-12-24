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

/** One named bit of a Nexus mask. [risky] bits can stop a node from hearing further commands once set. */
data class NexusMaskBit(val bit: Int, val name: String, val group: NexusBitGroup, val risky: Boolean = false)

enum class NexusBitGroup {
    FEATURES,
    PORTS,
    TRACEROUTE,
    REQUESTS,
    DIRECT_MESSAGES,
    RATE_LIMITS,
    TELEMETRY,
    POSITION,
    OTHER,
    UNKNOWN,
}

/**
 * The three 64-bit masks the firmware reads and writes whole. Bit numbers are the firmware's own (`getNexusDropHex`,
 * `getNexusOutDropHex`, the `FEATURE_*` bits): bit 0 is the least significant bit.
 */
@Suppress("MagicNumber") // The bit numbers are the firmware's wire format.
enum class NexusMaskKind(
    /** Asks a node for its mask. */
    val readCommand: String,
    private val writeVerb: String,
    /** The first words of the commands whose replies carry this mask. */
    internal val commandWords: Set<String>,
    /** What comes right before the hex in a reply. Anything else is not read as a mask. */
    internal val replyLabels: List<String>,
    val bits: List<NexusMaskBit>,
) {
    FEATURES(
        readCommand = "FEATURES",
        writeVerb = "FEATURES",
        commandWords = setOf("FEATURES"),
        replyLabels = listOf("JT FEATURES:"),
        bits =
        listOf(
            NexusMaskBit(0, "FORWARD_OPAQUE_TO_PHONE", NexusBitGroup.FEATURES),
            NexusMaskBit(1, "FORWARD_FOREIGN_PKI_TO_PHONE", NexusBitGroup.FEATURES),
            NexusMaskBit(2, "DISABLE_AGC_RESET", NexusBitGroup.FEATURES),
            NexusMaskBit(3, "LATEBASE", NexusBitGroup.FEATURES),
            NexusMaskBit(4, "RAW_TUNNEL_TO_PHONE", NexusBitGroup.FEATURES),
            NexusMaskBit(5, "BASEFILL", NexusBitGroup.FEATURES),
            NexusMaskBit(6, "BASEEARLY", NexusBitGroup.FEATURES),
        ),
    ),
    DROPS(
        readCommand = "HEXDROPS",
        writeVerb = "SETHEX",
        commandWords = setOf("HEXDROPS", "SETHEX"),
        replyLabels = listOf("JT HEXDROPS:", "JT: Drops updated to"),
        bits = INBOUND_DROP_BITS,
    ),
    OUT_DROPS(
        readCommand = "HEXOUTDROPS",
        writeVerb = "SETHEXOUT",
        commandWords = setOf("HEXOUTDROPS", "SETHEXOUT"),
        replyLabels = listOf("JT HEXOUTDROPS:", "JT: Output Drops updated to"),
        bits =
        listOf(
            NexusMaskBit(0, "NODEINFO", NexusBitGroup.PORTS),
            NexusMaskBit(1, "POSITION", NexusBitGroup.PORTS),
            NexusMaskBit(2, "TELEMETRY", NexusBitGroup.PORTS),
            NexusMaskBit(3, "TRACEROUTE", NexusBitGroup.PORTS),
            NexusMaskBit(4, "ADMIN", NexusBitGroup.PORTS),
            NexusMaskBit(5, "ROUTING", NexusBitGroup.PORTS),
        ),
    ),
    ;

    /** Replaces the node's whole mask with [mask]. */
    fun writeCommand(mask: Long): String = "$writeVerb 0x${formatNexusMask(mask)}"

    /**
     * Every bit set in [mask] or known by name, lowest first. A set bit this app has no name for is listed as unknown
     * rather than hidden, so it is sent back unchanged unless the user turns it off.
     */
    fun bitsFor(mask: Long): List<NexusMaskBit> {
        val known = bits.associateBy { it.bit }
        val unknown =
            (0 until Long.SIZE_BITS)
                .filter { it !in known && mask.hasBit(it) }
                .map { NexusMaskBit(it, "bit $it", NexusBitGroup.UNKNOWN) }
        return bits + unknown
    }
}

fun Long.hasBit(bit: Int): Boolean = (this ushr bit) and 1L == 1L

fun Long.withBit(bit: Int, on: Boolean): Long = if (on) this or (1L shl bit) else this and (1L shl bit).inv()

private const val HEX_RADIX = 16
private const val MASK_DIGITS = 16

/** The mask as the firmware prints it: sixteen uppercase hex digits, most significant first, no prefix. */
fun formatNexusMask(mask: Long): String = mask.toULong().toString(HEX_RADIX).uppercase().padStart(MASK_DIGITS, '0')

private val MASK_VALUE = Regex("^0[xX]([0-9A-Fa-f]{1,16})$")

/**
 * The mask in a reply to one of [kind]'s commands, or null.
 *
 * Replies are text for people and change between firmware versions, so this accepts exactly one shape and nothing else:
 * a line that starts with one of the kind's labels and whose remainder is `0x` plus one to sixteen hex digits. The
 * digits are a number written most significant first (the firmware prints the high half, then the low half), so the
 * last digit holds bits 0-3. That is not the vault file's layout, which stores the same value as little-endian bytes.
 *
 * The firmware puts a signature-status emoji and a space in front of most replies (`🔴 JT FEATURES: ...`), so one
 * leading word made only of symbols is skipped; a leading word with any letter or digit in it is not.
 */
fun parseNexusMask(kind: NexusMaskKind, reply: String): Long? = reply
    .lineSequence()
    .map { it.trim().withoutStatusMark().withNexusTag() }
    .firstNotNullOfOrNull { line ->
        kind.replyLabels
            .firstOrNull { line.startsWith(it) }
            ?.let { MASK_VALUE.matchEntire(line.removePrefix(it).trim()) }
            ?.groupValues
            ?.get(1)
            ?.toULongOrNull(HEX_RADIX)
            ?.toLong()
    }

/** The commands about [kind] aimed at [target] with whatever came back, newest first, readable as a mask or not. */
fun nexusMaskExchanges(exchanges: List<NexusExchange>, target: NexusTarget, kind: NexusMaskKind): List<NexusExchange> =
    exchanges.filter {
        it.target == target && it.command.substringBefore(' ').uppercase() in kind.commandWords
    }

/** One node's mask as it last reported it. */
data class NexusMaskReading(val senderNum: Int, val senderName: String, val mask: Long, val time: Long)

/** The newest mask each node reported for [kind] in answer to commands aimed at [target], newest first. */
fun nexusMaskReadings(
    exchanges: List<NexusExchange>,
    target: NexusTarget,
    kind: NexusMaskKind,
): List<NexusMaskReading> = nexusMaskExchanges(exchanges, target, kind)
    .asSequence()
    .flatMap { it.replies }
    .mapNotNull { reply ->
        parseNexusMask(kind, reply.body)?.let {
            NexusMaskReading(reply.senderNum, reply.senderName, it, reply.time)
        }
    }
    .sortedByDescending { it.time }
    .distinctBy { it.senderNum }
    .toList()

/** One bit a write would change. */
data class NexusBitChange(val bit: NexusMaskBit, val enabled: Boolean)

/**
 * What writing [to] changes on a node whose mask is [from]. With no [from] (the mask was never read, as with a blind
 * broadcast) only the bits being set can be listed; every other bit is cleared on whoever receives it.
 */
fun nexusMaskChanges(kind: NexusMaskKind, from: Long?, to: Long): List<NexusBitChange> =
    kind.bitsFor((from ?: 0L) or to).mapNotNull { bit ->
        val now = to.hasBit(bit.bit)
        if (from == null) {
            NexusBitChange(bit, true).takeIf { now }
        } else {
            NexusBitChange(bit, now).takeIf { now != from.hasBit(bit.bit) }
        }
    }

private val INBOUND_DROP_BITS =
    listOf(
        NexusMaskBit(0, "NODEINFO", NexusBitGroup.PORTS),
        NexusMaskBit(1, "POSITION", NexusBitGroup.PORTS),
        NexusMaskBit(2, "TELEMETRY", NexusBitGroup.PORTS),
        NexusMaskBit(3, "NEIGHBOR", NexusBitGroup.PORTS),
        NexusMaskBit(4, "TRACEROUTE", NexusBitGroup.TRACEROUTE),
        NexusMaskBit(5, "TRACEROUTE_REMOTE", NexusBitGroup.TRACEROUTE),
        NexusMaskBit(6, "TRACEROUTE_LOCAL", NexusBitGroup.TRACEROUTE),
        NexusMaskBit(7, "PRIVATE", NexusBitGroup.OTHER),
        NexusMaskBit(8, "HOP6", NexusBitGroup.OTHER),
        NexusMaskBit(9, "HOP7", NexusBitGroup.OTHER),
        NexusMaskBit(10, "REQ_NODEINFO", NexusBitGroup.REQUESTS),
        NexusMaskBit(11, "REQ_TELEMETRY", NexusBitGroup.REQUESTS),
        NexusMaskBit(12, "REQ_POSITION", NexusBitGroup.REQUESTS),
        NexusMaskBit(13, "ACKS", NexusBitGroup.PORTS),
        NexusMaskBit(14, "PKI", NexusBitGroup.DIRECT_MESSAGES, risky = true),
        NexusMaskBit(15, "PKI_REMOTE", NexusBitGroup.DIRECT_MESSAGES),
        NexusMaskBit(16, "PKI_LOCAL", NexusBitGroup.DIRECT_MESSAGES, risky = true),
        NexusMaskBit(17, "FAV_BYPASS", NexusBitGroup.OTHER),
        NexusMaskBit(18, "PREHOP", NexusBitGroup.OTHER),
        NexusMaskBit(19, "STORE_FORWARD", NexusBitGroup.PORTS),
        NexusMaskBit(20, "ADMIN", NexusBitGroup.PORTS, risky = true),
        NexusMaskBit(21, "TEXT", NexusBitGroup.PORTS, risky = true),
        NexusMaskBit(22, "KEYVER", NexusBitGroup.PORTS),
        NexusMaskBit(23, "ALERT", NexusBitGroup.PORTS),
        NexusMaskBit(24, "WAYPOINT", NexusBitGroup.PORTS),
        NexusMaskBit(25, "TRACEROUTE_DIRECT", NexusBitGroup.TRACEROUTE),
        NexusMaskBit(26, "TRACEROUTE_DIRECT_REMOTE", NexusBitGroup.TRACEROUTE),
        NexusMaskBit(27, "TRACEROUTE_DIRECT_LOCAL", NexusBitGroup.TRACEROUTE),
        NexusMaskBit(28, "SKIP_SKIP", NexusBitGroup.OTHER),
        NexusMaskBit(29, "RL_TEXT", NexusBitGroup.RATE_LIMITS, risky = true),
        NexusMaskBit(30, "RL_TRACE", NexusBitGroup.RATE_LIMITS),
        NexusMaskBit(31, "RL_OTHER", NexusBitGroup.RATE_LIMITS),
        NexusMaskBit(32, "TELE_DEVICE", NexusBitGroup.TELEMETRY),
        NexusMaskBit(33, "TELE_POWER", NexusBitGroup.TELEMETRY),
        NexusMaskBit(34, "TELE_ENV", NexusBitGroup.TELEMETRY),
        NexusMaskBit(35, "TELE_OTHER", NexusBitGroup.TELEMETRY),
        NexusMaskBit(36, "NO_MQTT", NexusBitGroup.OTHER),
        NexusMaskBit(37, "POS_MANUAL", NexusBitGroup.POSITION),
        NexusMaskBit(38, "POS_GPS", NexusBitGroup.POSITION),
        NexusMaskBit(39, "POS_OTHER", NexusBitGroup.POSITION),
        NexusMaskBit(42, "RL_NODEINFO", NexusBitGroup.RATE_LIMITS),
        NexusMaskBit(43, "RL_POSITION", NexusBitGroup.RATE_LIMITS),
        NexusMaskBit(44, "RL_TELEMETRY", NexusBitGroup.RATE_LIMITS),
        NexusMaskBit(45, "RL_PRIVATE", NexusBitGroup.RATE_LIMITS),
        NexusMaskBit(46, "BR_NODEINFO", NexusBitGroup.REQUESTS),
        NexusMaskBit(47, "BR_TELEMETRY", NexusBitGroup.REQUESTS),
        NexusMaskBit(48, "BR_POSITION", NexusBitGroup.REQUESTS),
    )
