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

/** OxiMesh's `SETADSB` status line: `OM ADS-B: ON 1090MHz frames:12 bad:0 JRAW:on | caps:ADSB`. */
data class AdsbNodeStatus(val on: Boolean, val frames: Long, val bad: Long, val jraw: Boolean, val supported: Boolean)

/** The newest reply from the connected node to a `SETADSB` command, and the status in it when it has one. */
data class AdsbReply(val text: String, val time: Long, val status: AdsbNodeStatus?)

/** The `SETADSB` commands, without the `/nexus-local` prefix. */
object AdsbCommands {
    const val STATUS = "SETADSB"
    const val ON = "SETADSB ON"
    const val OFF = "SETADSB OFF"
}

// Group numbers in STATUS_LINE.
private const val STATE = 1
private const val FRAMES = 2
private const val BAD = 3
private const val JRAW = 4
private const val CAPS = 5

private val STATUS_LINE =
    Regex("""OM ADS-B:\s*(ON|OFF)\s+1090MHz\s+frames:(\d+)\s+bad:(\d+)\s+JRAW:(on|off)\s*\|\s*caps:(\S+)""")

/** The status in [reply], or null when it is another `SETADSB` answer (`OM: ADS-B on in 5s...`). */
fun parseAdsbStatus(reply: String): AdsbNodeStatus? {
    val group = STATUS_LINE.find(reply)?.groupValues ?: return null
    return AdsbNodeStatus(
        on = group[STATE] == "ON",
        frames = group[FRAMES].toLongOrNull() ?: 0,
        bad = group[BAD].toLongOrNull() ?: 0,
        jraw = group[JRAW] == "on",
        supported = group[CAPS].split(',').any { it == "ADSB" },
    )
}

/** The newest reply the connected node sent to any `SETADSB` command, from whichever screen sent it. */
fun latestAdsbReply(exchanges: List<NexusExchange>): AdsbReply? = exchanges
    .asSequence()
    .filter { it.target == NexusTarget.Local && it.command.trim().uppercase().startsWith(AdsbCommands.STATUS) }
    .flatMap { it.replies.asSequence() }
    .maxByOrNull { it.time }
    ?.let { AdsbReply(it.body.trim(), it.time, parseAdsbStatus(it.body)) }

/** True when the reply says frames won't reach the phone: the status's `JRAW:off`, or the ON answer's warning. */
fun AdsbReply.rawTunnelOff(): Boolean = status?.jraw == false || "JRAW (RAW_TUNNEL_TO_PHONE) is off" in text
