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

/** Whether the connected radio passes raw MeshCore/RNode frames to the app (`FEATURES` bit 4, RAW_TUNNEL_TO_PHONE). */
enum class RawMode {
    ON,
    OFF,
}

/** The RAW state the connected radio last reported, and when that reply arrived (epoch millis). */
data class RawModeReading(val mode: RawMode, val time: Long)

/** Asks the connected radio for its feature mask. Read-only. */
const val RAW_MODE_CHECK_COMMAND = "/nexus-local FEATURES"

/** Turns the RAW tunnel on in the radio's RAM; it is lost at reboot unless [NEXUS_SAVE_COMMAND] follows. */
const val RAW_MODE_ON_COMMAND = "/nexus-local FEATURES RAW ON"

/** Writes every current Nexus setting, not only RAW, to the radio's vault so it survives a reboot. */
const val NEXUS_SAVE_COMMAND = "/nexus-local SAVE"

/** How long without a raw frame before the JenCore tabs suggest checking RAW mode. */
const val RAW_QUIET_MILLIS = 15 * 60 * 1000L

private const val RAW_TUNNEL_BIT = 1L shl 4

// Every FEATURES reply that carries the mask has `JT FEATURES:` and then `0x<hex>` on the same line: the status
// (`JT FEATURES: 0x...`), a named change (`JT FEATURES: RAW_TUNNEL_TO_PHONE ON (mask=0x...)`) and clearing everything
// (`JT FEATURES: off (mask=0x0)`). Errors (`bad hex`, `unknown name`, `bad verb`) carry no mask unless they quote one,
// so a quoted value is only accepted from the `mask=` form or right after the label.
private val MASK_AFTER_LABEL = Regex("""JT FEATURES:\s*0x([0-9A-Fa-f]{1,16})\b""")
private val MASK_IN_PARENS = Regex("""JT FEATURES:.*\(mask=0x([0-9A-Fa-f]{1,16})\)""")
private const val HEX_RADIX = 16

/** The RAW state in a `FEATURES` reply, or null when the text does not carry the mask. */
fun parseRawMode(reply: String): RawMode? = reply
    .withNexusTag()
    .lineSequence()
    .firstNotNullOfOrNull { line ->
        (MASK_AFTER_LABEL.find(line) ?: MASK_IN_PARENS.find(line))?.groupValues?.get(1)?.toULongOrNull(HEX_RADIX)
    }
    ?.let { mask -> if (mask.toLong() and RAW_TUNNEL_BIT != 0L) RawMode.ON else RawMode.OFF }

/**
 * The newest RAW state the connected radio reported, read from the replies to `/nexus-local FEATURES` commands (whoever
 * sent them: this screen, the console or the Nexus config screen). Null when no reply carried the mask.
 */
fun latestLocalRawMode(exchanges: List<NexusExchange>): RawModeReading? = exchanges
    .asSequence()
    .filter { it.target == NexusTarget.Local && it.command.trim().uppercase().startsWith("FEATURES") }
    .flatMap { exchange -> exchange.replies.asSequence() }
    .sortedByDescending { it.time }
    .firstNotNullOfOrNull { reply -> parseRawMode(reply.body)?.let { RawModeReading(it, reply.time) } }

/** True when no raw frame arrived in the last [RAW_QUIET_MILLIS], or none ever did. */
fun rawFramesQuiet(lastRawFrameTime: Long?, now: Long): Boolean =
    lastRawFrameTime == null || now - lastRawFrameTime > RAW_QUIET_MILLIS
