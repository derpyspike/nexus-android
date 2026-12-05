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
package org.meshtastic.feature.node.jencore.admin

import okio.ByteString
import org.meshtastic.core.model.MeshCoreLoginReply
import org.meshtastic.core.model.MeshCoreRepeaterStatus
import org.meshtastic.core.model.MeshCoreRequest
import org.meshtastic.core.model.MeshCoreRoute

/** Where a request to the repeater stands. */
enum class RequestState {
    IDLE,
    WAITING,
    ANSWERED,

    /** Nothing came back in time: wrong password, out of range, RAW off, or the frame was dropped. */
    NO_ANSWER,
}

/** Things any signed-in client may ask, guests included. */
enum class GuestQuery(val requestType: Int) {
    /** Firmware version, node name and owner text (firmware level 2 and newer). */
    OWNER(MeshCoreRequest.GET_OWNER_INFO),

    /** Battery and sensors; a guest gets only the base readings. */
    TELEMETRY(MeshCoreRequest.GET_TELEMETRY),

    /** Nodes the repeater hears directly, newest first. */
    NEIGHBOURS(MeshCoreRequest.GET_NEIGHBOURS),
}

/** One guest query: where it stands and the plain answer (tag included) once it came. */
data class GuestAnswer(
    val state: RequestState,
    /** Timestamp tag of the request still waiting; null once answered or given up. */
    val tag: Long? = null,
    val data: ByteString? = null,
    /** Phone time of the answer, in epoch millis. */
    val at: Long? = null,
)

/** One line of the console: a command we sent or an answer that came back. */
data class ConsoleLine(val time: Long, val outgoing: Boolean, val text: String)

/** Everything the app knows about its admin session with one repeater or room server. */
data class RepeaterSession(
    val publicKeyHex: String,
    val name: String,
    val nodeType: Int?,
    /** Path hash width to flood with: the one the repeater's advert used, so old repeaters are not sent wider ones. */
    val hashSize: Int,
    val login: RequestState = RequestState.IDLE,
    val loginReply: MeshCoreLoginReply? = null,
    /** Phone time of the login answer, in epoch millis. */
    val loggedInAt: Long? = null,
    /** The route the repeater sent back; null until one arrives, and again after a direct send went unanswered. */
    val route: MeshCoreRoute.Direct? = null,
    val statusState: RequestState = RequestState.IDLE,
    val status: MeshCoreRepeaterStatus? = null,
    val statusAt: Long? = null,
    /** Timestamp tag of the status request still waiting, matched against the answer's tag. */
    val statusTag: Long? = null,
    val console: List<ConsoleLine> = emptyList(),
    val guest: Map<GuestQuery, GuestAnswer> = emptyMap(),
) {
    /** True once any login was answered, whatever the role. */
    val signedIn: Boolean
        get() = loginReply != null

    val isAdmin: Boolean
        get() = loginReply?.isAdmin == true

    /** Role name from MeshCore's permission bits. */
    val role: AdminRole?
        get() = loginReply?.let { AdminRole.of(it.permissions, it.isAdmin) }
}

enum class AdminRole {
    GUEST,
    READ_ONLY,
    READ_WRITE,
    ADMIN,
    ;

    companion object {
        private const val ROLE_MASK = 0x03

        fun of(permissions: Int, isAdmin: Boolean): AdminRole =
            if (isAdmin) ADMIN else entries[(permissions and ROLE_MASK).coerceAtMost(READ_WRITE.ordinal)]
    }
}

/** How careful the app must be before sending a CLI command. */
enum class CliRisk {
    /** Only reads; sent at once. */
    READ_ONLY,

    /** Changes something; confirmed first. */
    CHANGE,

    /** Can cut the app off from the repeater (radio settings, keys, password, wiping); confirmed with a red warning. */
    LOCKOUT,
}

private val READ_ONLY_WORDS = setOf("ver", "board", "clock", "neighbors", "neighbours")
private val READ_ONLY_PREFIXES = listOf("get ", "stats-")
private val LOCKOUT_PREFIXES =
    listOf(
        "password",
        "erase",
        "start ota",
        "set radio",
        "set freq",
        "set bw",
        "set sf",
        "set cr",
        "set prv.key",
        "set path.hash.mode",
        "set tx",
        "set af",
        "set repeat",
        "region",
    )
private val WHITESPACE = Regex("\\s+")

/**
 * The risk of a MeshCore repeater CLI [command]. Anything not known to only read counts as a change, so a command this
 * list does not know is always confirmed. Lock-out commands are matched on their first words.
 */
fun cliRisk(command: String): CliRisk {
    val text = command.trim().lowercase().replace(WHITESPACE, " ")
    return when {
        LOCKOUT_PREFIXES.any { text == it || text.startsWith("$it ") || text.startsWith("$it.") } -> CliRisk.LOCKOUT
        text in READ_ONLY_WORDS || READ_ONLY_PREFIXES.any { text.startsWith(it) } -> CliRisk.READ_ONLY
        else -> CliRisk.CHANGE
    }
}

/** Commands offered as one-tap buttons; all read-only. */
val QUICK_CLI_COMMANDS = listOf("ver", "clock", "neighbors", "get name", "get radio", "get repeat", "get role")

/**
 * MeshCore timestamps must rise: a repeater ignores a login or request whose timestamp is not newer than the last one
 * it saw from us. This hands out the clock in seconds, but never the same value twice in a row.
 */
class RisingClock(private val nowSeconds: () -> Long) {
    private var last = 0L

    fun next(): Long {
        last = maxOf(nowSeconds(), last + 1)
        return last
    }
}
