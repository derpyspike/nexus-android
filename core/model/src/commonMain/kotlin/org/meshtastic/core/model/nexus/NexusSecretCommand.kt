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

/**
 * A Nexus command that sets a password (`JC ADMIN PW ...`, `JC ROOM PW ...` and the like).
 *
 * [masked] is the command without the password, for everything that is stored or shown. [local] says whether it is for
 * the connected radio; a password for any other node would cross the mesh.
 */
data class NexusSecretCommand(val masked: String, val local: Boolean)

// [\s\S] rather than DOT_MATCHES_ALL, which common code does not have.
private val SECRET =
    Regex(
        """^\s*(/(?:nexus|jentastic|jent|jt)(?:-([a-z]+))?\s+(?:[\s\S]*\s)?""" +
            """(?:JENCORE|JC|OC|MC|JEN_CORE|MESHCORE|MCORE)\s+""" +
            """(?:ADMIN|GUEST|READONLY|ROOM(?:\s+ADMIN)?)\s+(?:PW|PASSWORD))\s+\S[\s\S]*$""",
        RegexOption.IGNORE_CASE,
    )

/**
 * What stands in for the password. It is longer than the 15 bytes the firmware takes, so if a stored command is ever
 * sent again the radio refuses it instead of setting this as the password.
 */
private const val MASK = "•••••••• (hidden by the app)"

/** The secret in [text], or null when it is no command that sets a password. Clearing one carries no secret. */
fun nexusSecretCommand(text: String): NexusSecretCommand? = SECRET.matchEntire(text)?.let { match ->
    NexusSecretCommand(
        masked = "${match.groupValues[1]} $MASK",
        local = match.groupValues[2].equals("local", ignoreCase = true),
    )
}
