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
package org.meshtastic.core.model.nexus

/** The firmware's own help categories. */
enum class NexusCommandCategory {
    FIREWALL,
    SIGINT,
    SEND,
    ADMIN,
    SYSTEM,
    TARGETS,
    STORAGE,
    STEALTH,
}

/**
 * One Nexus command the app can suggest while typing. [usage] is the argument hint from the firmware's help, in its
 * wording, and is empty for commands whose arguments the help does not spell out.
 */
data class NexusCommandInfo(
    val name: String,
    val category: NexusCommandCategory,
    val usage: String = "",
    val aliases: List<String> = emptyList(),
)

/** The words a Nexus command line can start with, each addressing nodes in its own way. */
val NEXUS_DISPATCH_PREFIXES: List<Pair<String, String>> =
    listOf(
        "/nexus" to "every node that hears it",
        "/nexus-local" to "the connected radio",
        "/nexus-device" to "!nodeid: one node",
        "/nexus-group" to "name: the nodes of a group",
        "/nexus-node" to "short name: one node",
        "/nexus-mac" to "MAC suffix: one node",
    )

/** What an OxiMesh radio takes in any chat: the message goes out on that spreading factor, without the prefix. */
private const val SF_PREFIX = "/sf"
private const val SF_USAGE = "<5-12> <text>"

private fun command(category: NexusCommandCategory, name: String, usage: String = "", vararg aliases: String) =
    NexusCommandInfo(name, category, usage, aliases.toList())

/**
 * The commands offered for completion, taken from the firmware's `HELP` categories and the handlers this app already
 * talks to. It is a typing aid, not the firmware's command table: a command missing here still works when typed, and a
 * radio running other firmware may not know every command listed.
 */
val NEXUS_COMMANDS: List<NexusCommandInfo> =
    listOf(
        command(NexusCommandCategory.SYSTEM, "HELP", "[topic]"),
        command(NexusCommandCategory.SYSTEM, "INFO"),
        command(NexusCommandCategory.SYSTEM, "STATS"),
        command(NexusCommandCategory.SYSTEM, "SETTINGS"),
        command(NexusCommandCategory.SYSTEM, "RSSI"),
        command(NexusCommandCategory.SYSTEM, "RT"),
        command(NexusCommandCategory.SYSTEM, "SYS"),
        command(NexusCommandCategory.SYSTEM, "HW"),
        command(NexusCommandCategory.SYSTEM, "TELEMETRY"),
        command(NexusCommandCategory.SYSTEM, "POS"),
        command(NexusCommandCategory.SYSTEM, "COMPILATION"),
        command(NexusCommandCategory.SYSTEM, "VERSION", "", "V"),
        command(NexusCommandCategory.SYSTEM, "VAULT"),
        command(NexusCommandCategory.SYSTEM, "VS"),
        command(NexusCommandCategory.SYSTEM, "HEAP"),
        command(NexusCommandCategory.SYSTEM, "RAM", "", "MEM"),
        command(NexusCommandCategory.SYSTEM, "NODES"),
        command(NexusCommandCategory.SYSTEM, "FNODE"),
        command(NexusCommandCategory.SYSTEM, "GROUP"),
        command(NexusCommandCategory.SYSTEM, "TIME"),
        command(NexusCommandCategory.SYSTEM, "UTIL"),
        command(NexusCommandCategory.SYSTEM, "PHONE"),
        command(NexusCommandCategory.SYSTEM, "PMGT"),
        command(NexusCommandCategory.SYSTEM, "SMI"),
        command(NexusCommandCategory.SYSTEM, "GPIO"),
        command(NexusCommandCategory.SYSTEM, "WIFIOTA"),
        command(NexusCommandCategory.SYSTEM, "MCUINFO"),
        command(NexusCommandCategory.SYSTEM, "SENSORS"),
        command(NexusCommandCategory.SYSTEM, "LORA-STATUS", "", "LRS"),
        command(NexusCommandCategory.SYSTEM, "JC", "<OxiCore command>", "JENCORE", "OC"),
        command(NexusCommandCategory.SYSTEM, "SDS", "[seconds]: OxiMesh, deep sleep now"),
        command(NexusCommandCategory.SYSTEM, "BATSLEEP", "[ON|OFF]"),
        command(NexusCommandCategory.SYSTEM, "WINTER", "[hh:mm-hh:mm|OFF]"),
        command(NexusCommandCategory.SYSTEM, "FAKEHW", "[<model 0-254>]"),
        command(NexusCommandCategory.SYSTEM, "OXIOTA", "[OFFER [ch]|QUERY [ch]|STOP]"),
        command(NexusCommandCategory.FIREWALL, "FEATURES", "[LIST|OFF|<hex>|<NAME> [ON|OFF]]"),
        command(NexusCommandCategory.FIREWALL, "FIREWALL", "[DROPS|OUTDROPS|INVALIDS|PRALLOW|PRBLOCK]", "FW"),
        command(NexusCommandCategory.FIREWALL, "FIREWALLSTATS", "", "FWS"),
        command(NexusCommandCategory.FIREWALL, "DROPS"),
        command(NexusCommandCategory.FIREWALL, "DROP", "<tag>"),
        command(NexusCommandCategory.FIREWALL, "UNDROP", "<tag>"),
        command(NexusCommandCategory.FIREWALL, "OUTDROP", "<tag>"),
        command(NexusCommandCategory.FIREWALL, "UNOUTDROP", "<tag>"),
        command(NexusCommandCategory.FIREWALL, "HEXDROPS"),
        command(NexusCommandCategory.FIREWALL, "HEXOUTDROPS"),
        command(NexusCommandCategory.FIREWALL, "SETHEX", "<hex>"),
        command(NexusCommandCategory.FIREWALL, "SETHEXOUT", "<hex>"),
        command(NexusCommandCategory.FIREWALL, "INVALIDS", "", "INV"),
        command(NexusCommandCategory.FIREWALL, "INVALID", "<NULL|SPAIN|GERMANY|HW|ID>"),
        command(NexusCommandCategory.FIREWALL, "UNINVALID", "<NULL|SPAIN|GERMANY|HW|ID>", "UNINV"),
        command(NexusCommandCategory.FIREWALL, "PRALLOW"),
        command(NexusCommandCategory.FIREWALL, "PRBLOCK"),
        command(NexusCommandCategory.FIREWALL, "SS"),
        command(NexusCommandCategory.FIREWALL, "RL", "[TEXT|TRACE|OTHER|NI|PO|TL|PR <pkts/hr>] | BUCKETS", "RATELIMIT"),
        command(NexusCommandCategory.FIREWALL, "FSIG"),
        command(NexusCommandCategory.SIGINT, "RSSILOG"),
        command(NexusCommandCategory.SIGINT, "NETSCAN"),
        command(NexusCommandCategory.SIGINT, "CLIENTSCAN", "[!id]"),
        command(NexusCommandCategory.SIGINT, "FREQSCAN", "<MHz> <BW>"),
        command(NexusCommandCategory.SIGINT, "PRESETSCAN", "<preset> [minutes] | CANCEL"),
        command(NexusCommandCategory.SIGINT, "PRESETSWEEP", "[minutes] | CANCEL"),
        command(NexusCommandCategory.SIGINT, "NOISE"),
        command(NexusCommandCategory.SIGINT, "PPING"),
        command(NexusCommandCategory.SIGINT, "CHASH"),
        command(NexusCommandCategory.SIGINT, "DBINFO"),
        command(NexusCommandCategory.SIGINT, "MODULES"),
        command(NexusCommandCategory.SIGINT, "INFRA"),
        command(NexusCommandCategory.SIGINT, "RELAYS", "", "RY"),
        command(NexusCommandCategory.SIGINT, "SRELAY", "<*hex>"),
        command(NexusCommandCategory.SIGINT, "SEARCHKEY", "<base64>"),
        command(NexusCommandCategory.SIGINT, "HOPSTATS", "", "HS"),
        command(NexusCommandCategory.SIGINT, "HOPMATRIX", "", "HM"),
        command(NexusCommandCategory.SIGINT, "TRANSSTATS"),
        command(NexusCommandCategory.SIGINT, "PACKETSTATS", "", "PS"),
        command(NexusCommandCategory.SIGINT, "SORTEDPACKETSTATS"),
        command(NexusCommandCategory.SIGINT, "CHANNELSTATS", "", "CHS"),
        command(NexusCommandCategory.SIGINT, "SORTEDCHANNELSTATS", "", "SCHS"),
        command(NexusCommandCategory.SIGINT, "LORACHIPSTATS", "[RESET]", "LCS"),
        command(NexusCommandCategory.SEND, "TEXTC", "<ch> <msg>"),
        command(NexusCommandCategory.SEND, "DM", "[!id|name] [msg]"),
        command(NexusCommandCategory.SEND, "REDIRECT", "", "R"),
        command(NexusCommandCategory.SEND, "SENDPOS"),
        command(NexusCommandCategory.SEND, "SENDNODE"),
        command(NexusCommandCategory.ADMIN, "SAVE"),
        command(NexusCommandCategory.ADMIN, "LOAD"),
        command(NexusCommandCategory.ADMIN, "MACRO", "SET <name> <cmd> | RUN <name> | DEL <name> | LIST", "MC"),
        command(NexusCommandCategory.ADMIN, "MR", "<macro name>"),
        command(NexusCommandCategory.ADMIN, "CRON", "ADD PER <sec>|SCH <HH:MM>|AT <unix> <cmd> | REM <id> | LIST"),
        command(NexusCommandCategory.ADMIN, "ALIAS"),
        command(NexusCommandCategory.ADMIN, "SKEY", "[1|2] [key]"),
        command(NexusCommandCategory.ADMIN, "DM-FORWARD"),
        command(NexusCommandCategory.ADMIN, "BD", "SET <1..300> | GET"),
        command(NexusCommandCategory.ADMIN, "SETCHNAME", "<idx> <name>"),
        command(NexusCommandCategory.ADMIN, "SETCHPSK", "<idx> <psk>"),
        command(NexusCommandCategory.ADMIN, "ADDCH", "<name> [psk]"),
        command(NexusCommandCategory.ADMIN, "DELCH", "<idx>"),
        command(NexusCommandCategory.ADMIN, "SETROLE", "<role> [RAM]"),
        command(
            NexusCommandCategory.ADMIN,
            "VOLT",
            "[LIST|STATUS] | <1..4> OFF | <1..4> <V> <HIGH|LOW> <CMD|HIB|WAKE> ...",
        ),
        command(NexusCommandCategory.ADMIN, "SPLIT"),
        command(
            NexusCommandCategory.ADMIN,
            "TIER",
            "[STATUS|MADRID|CAT|EU868|MADTEST<1-4>|APPLY|OFF|CLEAR|MAIN|SIDE|TX|TXCHANNEL|CR|PWR|MCTX|SPLIT|BRIDGE]",
        ),
        command(NexusCommandCategory.ADMIN, "CONVOLUTIONAL", "[ON [8|9]|OFF]", "CONV"),
        command(NexusCommandCategory.ADMIN, "APC"),
        command(NexusCommandCategory.ADMIN, "SETPOWER", "<dBm>"),
        command(NexusCommandCategory.ADMIN, "OKTOMQTT"),
        command(NexusCommandCategory.ADMIN, "BELL"),
        command(NexusCommandCategory.ADMIN, "PLAY"),
        command(NexusCommandCategory.ADMIN, "FULLCONFIGDUMP", "", "FCD"),
        command(NexusCommandCategory.TARGETS, "FAV"),
        command(NexusCommandCategory.TARGETS, "UNFAV"),
        command(NexusCommandCategory.TARGETS, "IGNORE"),
        command(NexusCommandCategory.TARGETS, "UNIGNORE"),
        command(NexusCommandCategory.TARGETS, "NIGN", "ADD <!id> | REM <!id> | LIST"),
        command(NexusCommandCategory.STORAGE, "LS"),
        command(NexusCommandCategory.STORAGE, "RM"),
        command(NexusCommandCategory.STORAGE, "CAT"),
        command(NexusCommandCategory.STORAGE, "FS"),
        command(NexusCommandCategory.STEALTH, "REBROADCAST"),
        command(NexusCommandCategory.STEALTH, "BASETEXTS"),
    )

/**
 * One line the typing aid offers. Picking it replaces the text from [replaceFrom] to the end with [insert]; a
 * suggestion with an empty [insert] is only a hint (the arguments a finished command takes) and changes nothing.
 */
data class NexusCompletion(val label: String, val detail: String, val replaceFrom: Int, val insert: String)

private const val DEFAULT_LIMIT = 6
private val SELECTOR_PREFIXES = setOf("/nexus-device", "/nexus-group", "/nexus-node", "/nexus-mac")
private val ALIAS_PREFIXES = listOf("/jentastic", "/jent", "/jt")

/** `/jt-device` and friends are the same dispatchers under another name. */
private fun canonicalPrefix(word: String): String {
    val lower = word.lowercase()
    val alias = ALIAS_PREFIXES.firstOrNull { lower == it || lower.startsWith("$it-") } ?: return lower
    return "/nexus" + lower.removePrefix(alias)
}

/**
 * What to offer for a command line being typed, best match first, or nothing when [text] is not the start of a Nexus
 * command. It looks only at a single line starting with `/`: first the dispatch word, then (after a selector where the
 * dispatch word takes one) the command word, and once that is complete its argument hint.
 */
fun nexusCompletions(text: String, limit: Int = DEFAULT_LIMIT): List<NexusCompletion> {
    val firstSpace = text.indexOf(' ')
    return when {
        !text.startsWith("/") || '\n' in text -> emptyList()
        firstSpace < 0 -> dispatchMatches(text.lowercase(), limit)
        text.equals("$SF_PREFIX ", ignoreCase = true) -> listOf(NexusCompletion(SF_PREFIX, SF_USAGE, text.length, ""))
        else -> commandWordStart(text, firstSpace)?.let { commandCompletions(text, it, limit) }.orEmpty()
    }
}

private fun dispatchMatches(typed: String, limit: Int): List<NexusCompletion> =
    (NEXUS_DISPATCH_PREFIXES + (SF_PREFIX to "$SF_USAGE: send on that spreading factor (OxiMesh only)"))
        .filter {
            it.first.startsWith(typed) && it.first != typed
        }
        .take(limit)
        .map { NexusCompletion(it.first, it.second, 0, "${it.first} ") }

/** Where the command word starts, past the dispatch word and its selector; null while those are not finished. */
private fun commandWordStart(text: String, firstSpace: Int): Int? {
    val prefix = canonicalPrefix(text.substring(0, firstSpace))
    val afterPrefix = firstSpace.skipSpaces(text)
    val selectorEnd = text.indexOf(' ', afterPrefix)
    return when {
        NEXUS_DISPATCH_PREFIXES.none { it.first == prefix } -> null
        prefix !in SELECTOR_PREFIXES -> afterPrefix
        selectorEnd < 0 -> null
        else -> selectorEnd.skipSpaces(text)
    }
}

private fun commandCompletions(text: String, wordStart: Int, limit: Int): List<NexusCompletion> {
    val typed = text.substring(wordStart)
    val wordEnd = typed.indexOf(' ')
    return if (wordEnd < 0) commandMatches(typed, wordStart, limit) else usageHint(typed.substring(0, wordEnd), text)
}

private fun Int.skipSpaces(text: String): Int {
    var index = this
    while (index < text.length && text[index] == ' ') index++
    return index
}

private fun commandMatches(typed: String, wordStart: Int, limit: Int): List<NexusCompletion> {
    if (typed.isEmpty()) return emptyList()
    val upper = typed.uppercase()
    return NEXUS_COMMANDS.filter { info -> info.name.startsWith(upper) || info.aliases.any { it.startsWith(upper) } }
        .sortedWith(compareBy({ !it.name.startsWith(upper) }, { it.name.length }))
        .take(limit)
        .map { info ->
            val detail = listOf(info.usage, info.aliases.joinToString(", ")).filter { it.isNotEmpty() }
            NexusCompletion(info.name, detail.joinToString("  ·  "), wordStart, "${info.name} ")
        }
}

private fun usageHint(word: String, text: String): List<NexusCompletion> {
    val upper = word.uppercase()
    val info = NEXUS_COMMANDS.firstOrNull { it.name == upper || upper in it.aliases }
    return if (info == null || info.usage.isEmpty()) {
        emptyList()
    } else {
        listOf(NexusCompletion(info.name, info.usage, text.length, ""))
    }
}
