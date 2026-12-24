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

/** What a node said about a part of OxiCore that not every firmware image has. */
sealed interface JenCorePart<out T> {
    data class Present<T>(val value: T) : JenCorePart<T>

    /** The firmware on the node was built without it. */
    data object NotBuilt : JenCorePart<Nothing>
}

val <T : Any> JenCorePart<T>.valueOrNull: T?
    get() = (this as? JenCorePart.Present<T>)?.value

/** Who may log in to an OxiMesh node from a MeshCore app. The firmware tells whether a password is set, never which. */
data class JenCoreRemoteAccess(
    val adminOn: Boolean,
    val adminPassword: Boolean,
    val guestOn: Boolean,
    /** False with [guestOn] means anyone may log in as a guest. */
    val guestPassword: Boolean,
    /** Read-only logins have no switch: they work while this password is set. */
    val readOnlyPassword: Boolean,
    val clients: Int,
)

/**
 * The MeshCore room an OxiMesh node hosts. [key] is the start of its public key; null until it was first switched on.
 */
data class JenCoreRoom(
    val on: Boolean,
    val name: String?,
    val key: String?,
    val password: Boolean,
    val adminPassword: Boolean,
    val open: Boolean,
    val members: Int,
    val posts: Int,
)

enum class JenCoreRole {
    ADMIN,
    GUEST,
    READONLY,
}

const val JENCORE_MAX_PASSWORD_BYTES = 15
const val JENCORE_MAX_ROOM_NAME_BYTES = 31
const val JENCORE_MAX_ROOM_POST_BYTES = 151

private val ACCESS =
    Regex(
        """^remote admin: ADMIN (ON|OFF) \(password (set|none)\) \| """ +
            """GUEST (ON|OFF) \(password (set|none: open)\) \| """ +
            """READONLY \(password (set|none)\) \| (\d+) client\(s\)$""",
    )
private val ROOM =
    Regex(
        """^room (ON|OFF)(?: \| name "(.*)")? \| (?:key ([0-9a-f]{8})|no key yet) \| password (set|none) \| """ +
            """admin password (set|none) \| open (yes|no) \| (\d+) member\(s\) \| (\d+) post\(s\)$""",
    )
private const val ACCESS_NOT_BUILT = "remote admin is not built into this firmware"
private const val ROOM_NOT_BUILT = "the room server is not built into this firmware"

/** The login settings in a `JENCORE ADMIN` reply, or null for anything else. */
@Suppress("MagicNumber") // The numbers are the pattern's groups.
fun parseJenCoreAccess(reply: String): JenCorePart<JenCoreRemoteAccess>? {
    val text = jenCoreText(reply)
    if (text == ACCESS_NOT_BUILT) return JenCorePart.NotBuilt
    return text
        ?.let { ACCESS.matchEntire(it) }
        ?.groupValues
        ?.let { groups ->
            JenCorePart.Present(
                JenCoreRemoteAccess(
                    adminOn = groups[1] == "ON",
                    adminPassword = groups[2] == "set",
                    guestOn = groups[3] == "ON",
                    guestPassword = groups[4] == "set",
                    readOnlyPassword = groups[5] == "set",
                    clients = groups[6].toInt(),
                ),
            )
        }
}

/** The room in a `JENCORE ROOM` reply, or null for anything else. */
@Suppress("MagicNumber") // The numbers are the pattern's groups.
fun parseJenCoreRoom(reply: String): JenCorePart<JenCoreRoom>? {
    val text = jenCoreText(reply)
    if (text == ROOM_NOT_BUILT) return JenCorePart.NotBuilt
    return text
        ?.let { ROOM.matchEntire(it) }
        ?.groupValues
        ?.let { groups ->
            JenCorePart.Present(
                JenCoreRoom(
                    on = groups[1] == "ON",
                    name = groups[2].ifEmpty { null },
                    key = groups[3].ifEmpty { null },
                    password = groups[4] == "set",
                    adminPassword = groups[5] == "set",
                    open = groups[6] == "yes",
                    members = groups[7].toInt(),
                    posts = groups[8].toInt(),
                ),
            )
        }
}

private fun String.fits(bytes: Int) = isNotEmpty() && encodeToByteArray().size <= bytes && none { it.isISOControl() }

/**
 * A password the firmware takes as typed: 1 to 15 bytes. Spaces at the ends are refused, because the firmware drops
 * them and the password would then not be the one that was typed.
 */
fun jenCorePasswordOrNull(input: String): String? = input.takeIf {
    it.fits(JENCORE_MAX_PASSWORD_BYTES) && it == it.trim()
}

fun jenCoreRoomNameOrNull(input: String): String? = input.trim().takeIf { it.fits(JENCORE_MAX_ROOM_NAME_BYTES) }

fun jenCoreRoomPostOrNull(input: String): String? = input.trim().takeIf { it.fits(JENCORE_MAX_ROOM_POST_BYTES) }

/** The commands of the remote login and of the room, without a target prefix. The node saves each change by itself. */
object JenCoreAccessCommands {
    const val ACCESS = "JENCORE ADMIN"
    const val ROOM = "JENCORE ROOM"
    const val ROOM_RESET = "JENCORE ROOM RESET"

    private fun onOff(on: Boolean) = if (on) "ON" else "OFF"

    fun login(role: JenCoreRole, on: Boolean) = "JENCORE ${role.name} ${onOff(on)}"

    /** Sets the password of [role]; null clears it. */
    fun password(role: JenCoreRole, password: String?) = "JENCORE ${role.name} PW ${password.orEmpty()}".trim()

    fun room(on: Boolean) = "JENCORE ROOM ${onOff(on)}"

    fun roomOpen(open: Boolean) = "JENCORE ROOM OPEN ${onOff(open)}"

    fun roomName(name: String) = "JENCORE ROOM NAME $name"

    fun roomPassword(password: String?) = "JENCORE ROOM PW ${password.orEmpty()}".trim()

    fun roomAdminPassword(password: String?) = "JENCORE ROOM ADMIN PW ${password.orEmpty()}".trim()

    fun roomPost(text: String) = "JENCORE ROOM POST $text"

    fun roomAdvert(flood: Boolean) = if (flood) "JENCORE ROOM ADVERT" else "JENCORE ROOM ADVERT LOCAL"
}
