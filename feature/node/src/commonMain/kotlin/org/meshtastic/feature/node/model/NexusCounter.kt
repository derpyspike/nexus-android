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

/** One counter of the firewall report. [bit] names the firewall switch it counts for, when it counts for one. */
data class NexusCounter(
    val group: String,
    val label: String,
    val value: Long,
    val bit: String? = null,
    val outbound: Boolean = false,
)

private class CounterLine(shape: String, val group: String, vararg val fields: Pair<String, String?>) {
    /**
     * [shape] is the line as printed, with `#` for a counter, `%` for a bracketed percentage and a space for any gap.
     */
    val regex: Regex =
        Regex(
            "^" +
                shape.split(' ').joinToString("\\s+") { word ->
                    Regex.escape(word).replace("#", "\\E(\\d+)\\Q").replace("%", "\\E\\(\\d+\\.\\d%\\)\\Q")
                } +
                "$",
        )
}

private val FIREWALL_LINES =
    listOf(
        CounterLine("Processed: #", "Total", "Processed" to null),
        CounterLine(
            "Bypass: # % NXS:# FAV:#",
            "Total",
            "Bypassed" to null,
            "Bypass Nexus" to null,
            "Bypass fav" to null,
        ),
        CounterLine("Drop: # %", "Total", "Dropped" to null),
        CounterLine("Accept: # %", "Total", "Accepted" to null),
        CounterLine(
            "PKI: # (L:# R:#) PRIV: # WL: # BL: #",
            "Direct",
            "PKI" to "PKI",
            "PKI local" to "PKI_LOCAL",
            "PKI remote" to "PKI_REMOTE",
            "Private" to "PRIVATE",
            "Whitelist" to null,
            "Blacklist" to null,
        ),
        CounterLine("Relay: # IDR: #", "Relay", "Relay" to null, "IDR" to null),
        CounterLine(
            "HOP: 6:# 7:# PRE: # ACKS: #",
            "Hops",
            "Hop 6" to "HOP6",
            "Hop 7" to "HOP7",
            "Pre-hop" to "PREHOP",
            "ACKs" to "ACKS",
        ),
        CounterLine(
            "Req: NI:# PO:# TL:#",
            "Requests",
            "NodeInfo" to "REQ_NODEINFO",
            "Position" to "REQ_POSITION",
            "Telemetry" to "REQ_TELEMETRY",
        ),
        CounterLine(
            "BReq: NI:# PO:# TL:#",
            "Broadcast requests",
            "NodeInfo" to "BR_NODEINFO",
            "Position" to "BR_POSITION",
            "Telemetry" to "BR_TELEMETRY",
        ),
        CounterLine(
            "Port: NI:# PO:# TL:#",
            "Ports",
            "NodeInfo" to "NODEINFO",
            "Position" to "POSITION",
            "Telemetry" to "TELEMETRY",
        ),
        CounterLine(
            "Port: NB:# TR:# SF:#",
            "Ports",
            "Neighbor" to "NEIGHBOR",
            "Traceroute" to "TRACEROUTE",
            "Store & forward" to "STORE_FORWARD",
        ),
        CounterLine(
            "Port: AD:# TX:# KV:# AL:# WP:#",
            "Ports",
            "Admin" to "ADMIN",
            "Text" to "TEXT",
            "Key verification" to "KEYVER",
            "Alert" to "ALERT",
            "Waypoint" to "WAYPOINT",
        ),
        CounterLine(
            "TL Sub: Dev:# Pwr:# Env:# Oth:#",
            "Telemetry",
            "Device" to "TELE_DEVICE",
            "Power" to "TELE_POWER",
            "Environment" to "TELE_ENV",
            "Other" to "TELE_OTHER",
        ),
        CounterLine(
            "POS Src: Man:# GPS:# Oth:# NoMQTT: #",
            "Position",
            "Manual" to "POS_MANUAL",
            "GPS" to "POS_GPS",
            "Other" to "POS_OTHER",
            "No MQTT" to "NO_MQTT",
        ),
        CounterLine("Trace Loc:# Rem:#", "Traceroute", "Local" to "TRACEROUTE_LOCAL", "Remote" to "TRACEROUTE_REMOTE"),
        CounterLine(
            "Trace Dir:# (L:# R:#)",
            "Traceroute",
            "Direct" to "TRACEROUTE_DIRECT",
            "Direct local" to "TRACEROUTE_DIRECT_LOCAL",
            "Direct remote" to "TRACEROUTE_DIRECT_REMOTE",
        ),
        CounterLine("Vanilla Ignore: # Nexus-Ignored: #", "Ignored", "Vanilla ignore" to null, "Nexus ignore" to null),
        CounterLine(
            "OUT Drop: NI:# PO:# TL:# TR:# AD:# RO:#",
            "Outbound",
            "NodeInfo" to "NODEINFO",
            "Position" to "POSITION",
            "Telemetry" to "TELEMETRY",
            "Traceroute" to "TRACEROUTE",
            "Admin" to "ADMIN",
            "Routing" to "ROUTING",
        ),
        CounterLine("Sig Drop: #", "Signature", "Signature" to null),
        CounterLine("Fwd Phone: Opaque:# ForeignPKI:#", "Forwarded to phone", "Opaque" to null, "Foreign PKI" to null),
        CounterLine("RL Seen: TX:# TR:# OT:#", "Rate limit seen", "Text" to null, "Trace" to null, "Other" to null),
        CounterLine(
            "RL Seen: NI:# PO:# TL:# PR:#",
            "Rate limit seen",
            "NodeInfo" to null,
            "Position" to null,
            "Telemetry" to null,
            "Private" to null,
        ),
        CounterLine("RL Pass: TX:# TR:# OT:#", "Rate limit passed", "Text" to null, "Trace" to null, "Other" to null),
        CounterLine(
            "RL Pass: NI:# PO:# TL:# PR:#",
            "Rate limit passed",
            "NodeInfo" to null,
            "Position" to null,
            "Telemetry" to null,
            "Private" to null,
        ),
        CounterLine(
            "RL Drop: TX:# TR:# OT:#",
            "Rate limit dropped",
            "Text" to "RL_TEXT",
            "Trace" to "RL_TRACE",
            "Other" to "RL_OTHER",
        ),
        CounterLine(
            "RL Drop: NI:# PO:# TL:# PR:#",
            "Rate limit dropped",
            "NodeInfo" to "RL_NODEINFO",
            "Position" to "RL_POSITION",
            "Telemetry" to "RL_TELEMETRY",
            "Private" to "RL_PRIVATE",
        ),
    )

private const val OUTBOUND_GROUP = "Outbound"

/** The counters of a `FIREWALLSTATS` answer, in the report's order; empty when no line has a known shape. */
fun parseFirewallStats(lines: List<String>): List<NexusCounter> = lines.flatMap { line ->
    FIREWALL_LINES.firstNotNullOfOrNull { shape ->
        shape.regex.matchEntire(line.trim())?.let { match ->
            shape.fields.mapIndexedNotNull { index, (label, bit) ->
                match.groupValues.getOrNull(index + 1)?.toLongOrNull()?.let {
                    NexusCounter(shape.group, label, it, bit, outbound = shape.group == OUTBOUND_GROUP)
                }
            }
        }
    }
        .orEmpty()
}

/** How many packets each firewall switch of [kind] has dropped, by the switch's name, from a firewall report. */
fun firewallDropCounts(counters: List<NexusCounter>, kind: NexusMaskKind): Map<String, Long> {
    val outbound = kind == NexusMaskKind.OUT_DROPS
    return counters
        .filter { kind != NexusMaskKind.FEATURES && it.bit != null && it.outbound == outbound }
        .associate { it.bit.orEmpty() to it.value }
}
