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

/** Noise in dBm while a node listened on another preset. */
data class NexusScanNoise(val average: Float, val deviation: Float, val min: Int, val max: Int)

/**
 * The packets heard on a preset. The firmware tells protocols apart by each packet's shape: a good guess, not proof.
 */
data class NexusScanPackets(val meshtastic: Int, val meshCore: Int, val rnode: Int, val unclear: Int, val bad: Int) {
    val total: Int
        get() = meshtastic + meshCore + rnode + unclear
}

/**
 * One `PRESETSCAN` result, or one step of a `PRESETSWEEP` with its [step] (`3/46`). [link] is the frequency, bandwidth
 * and spreading factor as the node wrote them. [packets] is null when the radio cannot take the preset, [noise] when
 * there was no reading, and [best] (RSSI and SNR) when nothing was heard.
 */
data class NexusPresetScan(
    val preset: String,
    val minutes: Int,
    val step: String?,
    val link: String,
    val noise: NexusScanNoise?,
    val packets: NexusScanPackets?,
    val best: String?,
)

/** A scan result and the node that sent it. */
data class NexusPresetScanReading(val uuid: Long, val senderName: String, val result: NexusPresetScan, val time: Long)

val NEXUS_SCAN_MINUTES = 1..60
const val NEXUS_SCAN_DEFAULT_MINUTES = 5

/** A selection of the firmware's presets; it knows more, so a name can be typed too. */
val NEXUS_SCAN_PRESETS =
    listOf(
        "LONGFAST",
        "LONGMODERATE",
        "LONGSLOW",
        "LONGTURBO",
        "MEDFAST",
        "MEDSLOW",
        "SHORTFAST",
        "SHORTSLOW",
        "SHORTTURBO",
        "NARROWFAST",
        "NARROWSLOW",
        "SFNARROW",
        "NARROWPLUS",
        "SHORTPLUS",
        "LITEFAST",
        "LITESLOW",
        "MADMESH",
        "CZECHIA",
    )

private val HEAD = Regex("""^OM (?:PSCAN|PSWEEP (\d+/\d+)) (\S+) (\d+)m$""")
private val NOISE = Regex("""^Noise avg (-?\d+\.\d) sd (\d+\.\d) min (-?\d+) max (-?\d+)$""")
private val PACKETS = Regex("""^MT (\d+) MC (\d+) RN (\d+) \? (\d+) bad (\d+)$""")
private const val BEST = "Best "
private val PRESET_NAME = Regex("""[A-Z0-9_]{1,16}""")

/** The result in a scan's reply, or null for anything else (the "started" message, a refusal). */
@Suppress("MagicNumber") // The numbers are the patterns' groups.
fun parseNexusPresetScan(reply: String): NexusPresetScan? {
    val lines = reply.withoutStatusMark().lines().map { it.trim() }
    val head = lines.firstOrNull()?.let { HEAD.matchEntire(it) }?.groupValues
    val link = lines.getOrNull(1)
    if (head == null || link == null) return null
    return NexusPresetScan(
        preset = head[2],
        minutes = head[3].toInt(),
        step = head[1].ifEmpty { null },
        link = link,
        noise =
        lines
            .firstNotNullOfOrNull { NOISE.matchEntire(it) }
            ?.groupValues
            ?.let { NexusScanNoise(it[1].toFloat(), it[2].toFloat(), it[3].toInt(), it[4].toInt()) },
        packets =
        lines
            .firstNotNullOfOrNull { PACKETS.matchEntire(it) }
            ?.groupValues
            ?.drop(1)
            ?.map { it.toInt() }
            ?.let { NexusScanPackets(it[0], it[1], it[2], it[3], it[4]) },
        best = lines.firstOrNull { it.startsWith(BEST) }?.removePrefix(BEST),
    )
}

private val SCAN_WORDS = setOf("PRESETSCAN", "PRESETSWEEP")

fun nexusScanExchanges(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusExchange> = exchanges.filter {
    it.target == target && it.command.substringBefore(' ').uppercase() in SCAN_WORDS
}

/** Every result still in the conversation, newest first. */
fun nexusScanReadings(exchanges: List<NexusExchange>, target: NexusTarget): List<NexusPresetScanReading> =
    nexusScanExchanges(exchanges, target)
        .flatMap { it.replies }
        .mapNotNull { reply ->
            parseNexusPresetScan(reply.body)?.let {
                NexusPresetScanReading(reply.uuid, reply.senderName, it, reply.time)
            }
        }
        .sortedByDescending { it.time }

/** A preset name as the firmware takes one, or null. */
fun nexusPresetNameOrNull(input: String): String? = input.trim().uppercase().takeIf { PRESET_NAME.matches(it) }

object NexusScanCommands {
    const val CANCEL = "PRESETSCAN CANCEL"

    fun scan(preset: String, minutes: Int) = "PRESETSCAN $preset $minutes"

    fun sweep(minutes: Int) = "PRESETSWEEP $minutes"
}
