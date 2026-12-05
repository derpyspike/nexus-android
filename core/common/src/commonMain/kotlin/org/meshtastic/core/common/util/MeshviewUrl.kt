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
package org.meshtastic.core.common.util

/** Public Meshview instance used until the user configures another one. */
const val DEFAULT_MESHVVIEW_BASE_URL = "https://meshview.meshtastic.es"

/**
 * Builds the packet-lookup URL on a Meshview instance, or `null` when there is nothing to open.
 *
 * [baseUrl] is the instance root, optionally with a path (for example `https://meshview.example/mesh`); the
 * `/packet/<id>` suffix is appended to it. Only absolute `http`/`https` URLs are accepted, so a malformed preference
 * never becomes an `intent://` or similar. A packet id of `0` means the app has no id for that row.
 *
 * Packet ids are unsigned 32-bit on the wire and Meshview indexes them that way, so the id is written unsigned: an id
 * with the top bit set is a negative [Int] here and would otherwise produce a link to a page that does not exist.
 */
fun meshviewPacketUrl(baseUrl: String, packetId: Int): String? {
    val base = baseUrl.trim().trimEnd('/')
    return if (packetId == 0 || !base.isHttpUrl()) null else "$base/packet/${packetId.toUInt()}"
}

private fun String.isHttpUrl(): Boolean {
    val scheme =
        when {
            startsWith("https://", ignoreCase = true) -> "https://"
            startsWith("http://", ignoreCase = true) -> "http://"
            else -> return false
        }
    val authority = substring(scheme.length).substringBefore('/')
    return authority.isNotBlank() && authority.none(Char::isWhitespace)
}
