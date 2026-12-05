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
package org.meshtastic.core.model

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import org.meshtastic.proto.ChannelSet

/**
 * A MeshCore group channel whose key the app knows: 16 bytes, or 32 when the second half is not all zeros (a 32-byte
 * key with an empty second half counts as its first 16 bytes, as in MeshCore and the Nexus firmware).
 */
data class MeshCoreChannel(val name: String, val key: ByteString) {
    /** The byte a `GRP_TXT` frame carries in front of its MAC: the first byte of SHA-256 over the key. */
    val hash: Int = key.sha256()[0].toInt() and BYTE_MASK

    companion object {
        /** A hashtag channel, whose key is the first 16 bytes of SHA-256 over its name including the `#`. */
        fun hashtag(name: String): MeshCoreChannel =
            MeshCoreChannel(name, name.encodeUtf8().sha256().substring(0, KEY_SIZE))

        /**
         * The MeshCore channel behind a radio channel named `JC:<name>` (or the older `MC:<name>`), whose PSK is the
         * MeshCore key. A `#tag` name without a usable PSK gets the hashtag key, as the firmware does. Null for any
         * other channel.
         */
        @Suppress("ReturnCount")
        fun fromRadioChannel(radioName: String, psk: ByteString): MeshCoreChannel? {
            val prefix = JENCORE_CHANNEL_PREFIXES.firstOrNull { radioName.startsWith(it) } ?: return null
            val name = radioName.substring(prefix.length).takeIf { it.isNotBlank() } ?: return null
            val key =
                when {
                    psk.size == KEY_SIZE -> psk

                    psk.size == 2 * KEY_SIZE && psk.substring(KEY_SIZE).toByteArray().all { it.toInt() == 0 } ->
                        psk.substring(0, KEY_SIZE)

                    psk.size == 2 * KEY_SIZE -> psk

                    else -> null
                }
            if (key != null) return MeshCoreChannel(name, key)
            return if (name.startsWith("#")) hashtag(name) else null
        }
    }
}

private val JENCORE_CHANNEL_PREFIXES = listOf("JC:", "MC:")

/**
 * [MESHCORE_KNOWN_CHANNELS] plus [extra] (usually the radio's own JC channels), without a second copy of a key already
 * in the list. A radio channel that shares a key with a known one keeps the known name.
 */
fun meshCoreChannelsWith(extra: List<MeshCoreChannel>): List<MeshCoreChannel> =
    (MESHCORE_KNOWN_CHANNELS + extra).distinctBy { it.key }

/** Every channel this app can open a `GRP_TXT` with: the known ones and the radio's JC channels in [channelSet]. */
fun meshCoreChannelsOf(channelSet: ChannelSet): List<MeshCoreChannel> =
    meshCoreChannelsWith(channelSet.settings.mapNotNull { MeshCoreChannel.fromRadioChannel(it.name, it.psk) })

/**
 * Channels anyone can read: MeshCore's default Public channel (its key is printed in the MeshCore docs and built into
 * the Nexus firmware) and hashtag channels, whose key anyone can work out from the name.
 */
val MESHCORE_KNOWN_CHANNELS: List<MeshCoreChannel> =
    listOf(
        MeshCoreChannel("Public", "8b3387e9c5cdea6ac9e5edbaa115cd72".decodeHex()),
        MeshCoreChannel.hashtag("#test"),
        MeshCoreChannel.hashtag("#bot"),
        MeshCoreChannel.hashtag("#wardriving"),
        MeshCoreChannel.hashtag("#b0b0t"),
        MeshCoreChannel.hashtag("#meshcore"),
        MeshCoreChannel.hashtag("#hamradio"),
        MeshCoreChannel.hashtag("#madrid"),
        MeshCoreChannel.hashtag("#jokes"),
        MeshCoreChannel.hashtag("#testing"),
    )

/** A decrypted MeshCore channel message. */
data class MeshCoreGroupText(
    /** Name of the channel whose key opened it. */
    val channel: String,
    /** When the sender says it wrote the message, in epoch seconds by its own clock. */
    val timestamp: Long,
    /** The name in front of `": "`, or null when the text has no such prefix. */
    val sender: String?,
    val text: String,
)

/**
 * Decrypts the payload of a MeshCore `GRP_TXT` frame (channel hash, 2-byte MAC, AES-128 blocks) with whichever of
 * [channels] matches. Returns null when no key fits, the MAC is wrong, or the message is not plain text.
 *
 * Mirrors `JenCoreCompanion::decodeGroupText` in the Nexus firmware.
 */
@Suppress("ReturnCount")
fun decodeMeshCoreGroupText(
    payload: ByteString,
    channels: List<MeshCoreChannel> = MESHCORE_KNOWN_CHANNELS,
): MeshCoreGroupText? {
    if (payload.size < HEADER_SIZE + Aes128.BLOCK_SIZE) return null
    val cipher = payload.substring(HEADER_SIZE)
    if (cipher.size % Aes128.BLOCK_SIZE != 0) return null
    val channelHash = payload[0].toInt() and BYTE_MASK
    val mac = payload.substring(1, HEADER_SIZE)
    return channels
        .asSequence()
        .filter { it.hash == channelHash && (it.key.size == KEY_SIZE || it.key.size == 2 * KEY_SIZE) }
        // MeshCore keys the HMAC with a 32-byte secret: the channel key, zero-filled when it has 16 bytes.
        .filter { cipher.hmacSha256(it.key.toByteArray().copyOf(2 * KEY_SIZE).toByteString()).startsWith(mac) }
        .firstNotNullOfOrNull { channel ->
            // AES-128 takes the first 16 bytes of the secret.
            Aes128.decryptEcb(channel.key.toByteArray().copyOf(KEY_SIZE), cipher.toByteArray())?.let {
                plainToGroupText(channel.name, it)
            }
        }
}

private fun plainToGroupText(channel: String, plain: ByteArray): MeshCoreGroupText? {
    // Byte 4 is the text type in its upper six bits; only plain text (0) is readable as a chat line.
    if (plain.size <= TEXT_AT || (plain[TEXT_TYPE_AT].toInt() and BYTE_MASK) shr TEXT_TYPE_SHIFT != 0) return null
    var timestamp = 0L
    for (i in 0 until TEXT_TYPE_AT) timestamp = timestamp or ((plain[i].toLong() and BYTE_MASK.toLong()) shl (i * BITS))
    var end = TEXT_AT
    while (end < plain.size && plain[end].toInt() != 0) end++
    val body = plain.toByteString(TEXT_AT, end - TEXT_AT).utf8()
    val split = body.indexOf(SENDER_SEPARATOR)
    return if (split > 0) {
        MeshCoreGroupText(channel, timestamp, body.substring(0, split), body.substring(split + SENDER_SEPARATOR.length))
    } else {
        MeshCoreGroupText(channel, timestamp, null, body)
    }
}

private const val KEY_SIZE = 16
private const val HEADER_SIZE = 3
private const val TEXT_TYPE_AT = 4
private const val TEXT_AT = 5
private const val TEXT_TYPE_SHIFT = 2
private const val BYTE_MASK = 0xFF
private const val BITS = 8
private const val SENDER_SEPARATOR = ": "
