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
@file:Suppress("MagicNumber")

package org.meshtastic.core.model

import okio.ByteString
import okio.ByteString.Companion.decodeHex

/** Something a MeshCore share link or QR code hands over. */
sealed interface MeshCoreShare {
    data class Contact(val name: String, val publicKey: ByteString, val nodeType: Int) : MeshCoreShare

    data class Channel(val name: String, val secret: ByteString) : MeshCoreShare
}

private const val CONTACT_PREFIX = "meshcore://contact/add?"
private const val CHANNEL_PREFIX = "meshcore://channel/add?"
private const val SCHEME = "meshcore://"
private const val KEY_HEX_LENGTH = 64
private const val SECRET_HEX_LENGTH = 32
private const val HEX_RADIX = 16
private val HEX_PATTERN = Regex("^[0-9a-fA-F]+$")

/** The link the MeshCore apps put in a contact QR code (`docs/qr_codes.md`). */
fun meshCoreContactLink(name: String, publicKey: ByteString, nodeType: Int = MeshCoreNodeType.CHAT): String =
    "${CONTACT_PREFIX}name=${percentEncode(name)}&public_key=${publicKey.hex()}&type=$nodeType"

/** The link the MeshCore apps put in a channel QR code. */
fun meshCoreChannelLink(name: String, secret: ByteString): String =
    "${CHANNEL_PREFIX}name=${percentEncode(name)}&secret=${secret.hex()}"

/**
 * Reads a contact or channel link, or `meshcore://` followed by the hex of an exported advert (whose signature must be
 * valid). Null for anything else.
 */
@Suppress("ReturnCount")
fun parseMeshCoreShare(text: String): MeshCoreShare? {
    val link = text.trim()
    if (link.startsWith(CONTACT_PREFIX, ignoreCase = true)) {
        val query = queryOf(link.substring(CONTACT_PREFIX.length))
        val key = query["public_key"]?.takeIf { it.length == KEY_HEX_LENGTH && HEX_PATTERN.matches(it) } ?: return null
        val type = query["type"]?.toIntOrNull() ?: MeshCoreNodeType.CHAT
        return MeshCoreShare.Contact(query["name"].orEmpty(), key.lowercase().decodeHex(), type)
    }
    if (link.startsWith(CHANNEL_PREFIX, ignoreCase = true)) {
        val query = queryOf(link.substring(CHANNEL_PREFIX.length))
        val name = query["name"]?.takeIf { it.isNotBlank() } ?: return null
        val secret =
            query["secret"]?.takeIf { it.length == SECRET_HEX_LENGTH && HEX_PATTERN.matches(it) } ?: return null
        return MeshCoreShare.Channel(name, secret.lowercase().decodeHex())
    }
    if (link.startsWith(SCHEME, ignoreCase = true)) {
        val hex = link.substring(SCHEME.length)
        if (hex.length % 2 != 0 || !HEX_PATTERN.matches(hex)) return null
        val info = MeshCoreFrameParser.parse(hex.lowercase().decodeHex()) ?: return null
        val key = info.publicKey ?: return null
        if (info.payloadType != MeshCoreCompanionPayload.ADVERT || !isMeshCoreAdvertSigned(info.payload)) return null
        return MeshCoreShare.Contact(info.nodeName.orEmpty(), key, info.nodeType ?: MeshCoreNodeType.CHAT)
    }
    return null
}

private fun queryOf(query: String): Map<String, String> {
    val pairs =
        query.split('&').mapNotNull { part ->
            val at = part.indexOf('=')
            if (at <= 0) null else part.substring(0, at).lowercase() to percentDecode(part.substring(at + 1))
        }
    return pairs.toMap()
}

private const val UNRESERVED = "-_.~"

private fun percentEncode(text: String): String = buildString {
    for (byte in text.encodeToByteArray()) {
        val c = (byte.toInt() and 0xFF).toChar()
        if ((c.isLetterOrDigit() && c.code < 0x80) || c in UNRESERVED) {
            append(c)
        } else {
            append('%').append((byte.toInt() and 0xFF).toString(HEX_RADIX).uppercase().padStart(2, '0'))
        }
    }
}

private fun percentDecode(text: String): String {
    val bytes = ArrayList<Byte>(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        val code = if (c == '%' && i + 2 < text.length) text.substring(i + 1, i + 3).toIntOrNull(HEX_RADIX) else null
        when {
            code != null -> {
                bytes.add(code.toByte())
                i += 3
            }

            c == '+' -> {
                bytes.add(' '.code.toByte())
                i++
            }

            else -> {
                c.toString().encodeToByteArray().forEach { bytes.add(it) }
                i++
            }
        }
    }
    return bytes.toByteArray().decodeToString()
}
