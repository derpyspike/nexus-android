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

import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.toByteString

/** MeshCore payload types the virtual companion sends or reads besides the admin ones. */
object MeshCoreCompanionPayload {
    const val ACK = 0x03
    const val ADVERT = 0x04
    const val GRP_TXT = 0x05
}

/** MeshCore text types (upper six bits of the flags byte). */
object MeshCoreTextType {
    const val PLAIN = 0
    const val CLI = 1

    /** Signed plain text: the text starts with the first 4 bytes of the sender's public key. */
    const val SIGNED = 2
}

/** MeshCore node types, the low nibble of an advert's flags. */
object MeshCoreNodeType {
    const val CHAT = 1
    const val REPEATER = 2
    const val ROOM = 3
    const val SENSOR = 4
}

private const val ROUTE_FLOOD = 1
private const val ROUTE_DIRECT = 2
private const val PATH_SIZE_SHIFT = 6
private const val PATH_COUNT_MASK = 0x3F
private const val ACK_SIZE = 4
private const val ATTEMPT_MASK = 0x03
private const val TEXT_AT = 5
private const val AUTHOR_PREFIX_SIZE = 4
private const val CHANNEL_KEY_SIZE = 16
private const val ADVERT_HAS_LOCATION = 0x10
private const val ADVERT_HAS_NAME = 0x80
private const val ADVERT_SIGNATURE_AT = 36
private const val ADVERT_APP_DATA_AT = 100
private const val SIGNATURE_SIZE = 64

/** Longest advert name MeshCore keeps (its `MAX_ADVERT_DATA_SIZE` leaves 32 bytes for the name). */
const val MESHCORE_MAX_NAME_BYTES = 31

/** Longest DM or channel text, in UTF-8 bytes; the official apps cap text at about the same. */
const val MESHCORE_MAX_TEXT_BYTES = 150

/** A DM ready to send: the frame, and the ACK code that proves it arrived. */
data class MeshCoreOutgoingText(val frame: ByteString, val ack: ByteString)

private fun le32(value: Long): ByteArray =
    byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())

private fun readLe32(bytes: ByteString, offset: Int): Long {
    if (offset + 4 > bytes.size) return 0
    return (bytes[offset].toLong() and 0xFF) or
        ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
        ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
        ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}

/**
 * The ACK code MeshCore expects for a text: the first 4 bytes of SHA-256 over the plain text (timestamp, flags, text,
 * no padding) followed by the sender's public key.
 */
fun meshCoreTextAck(plain: ByteArray, senderPublicKey: ByteString): ByteString =
    (plain + senderPublicKey.toByteArray()).toByteString().sha256().substring(0, ACK_SIZE)

/** The frames a MeshCore chat client sends: adverts, DMs, ACKs, PATH returns and channel messages. */
object MeshCoreCompanionFrames {
    private fun frame(payloadType: Int, route: MeshCoreRoute, payload: ByteString): ByteString {
        val buffer = Buffer()
        when (route) {
            is MeshCoreRoute.Flood -> writeFloodHeader(buffer, payloadType, route, payload)

            is MeshCoreRoute.Direct -> {
                buffer.writeByte((payloadType shl 2) or ROUTE_DIRECT)
                buffer.writeByte(route.pathLength)
                buffer.write(route.path)
            }
        }
        buffer.write(payload)
        return buffer.readByteString()
    }

    /** The app data of a chat advert: flags, the position when given, then the name. */
    fun advertAppData(
        name: String,
        latitudeI: Int?,
        longitudeI: Int?,
        nodeType: Int = MeshCoreNodeType.CHAT,
    ): ByteArray {
        val location = if (latitudeI != null && longitudeI != null) latitudeI to longitudeI else null
        val flags = nodeType or ADVERT_HAS_NAME or (if (location != null) ADVERT_HAS_LOCATION else 0)
        val buffer = Buffer().writeByte(flags)
        location?.let { (lat, lon) ->
            buffer.write(le32(lat.toLong()))
            buffer.write(le32(lon.toLong()))
        }
        buffer.write(name.encodeToByteArray().take(MESHCORE_MAX_NAME_BYTES).toByteArray())
        return buffer.readByteArray()
    }

    /**
     * A signed advert for [me]. [zeroHop] sends it as MeshCore's zero-hop advert (direct with an empty path, so
     * repeaters do not pass it on); otherwise it floods.
     */
    fun advert(
        me: MeshCoreIdentity,
        timestamp: Long,
        name: String,
        latitudeI: Int? = null,
        longitudeI: Int? = null,
        zeroHop: Boolean,
        flood: MeshCoreRoute.Flood = MeshCoreRoute.Flood(),
    ): ByteString {
        val appData = advertAppData(name, latitudeI, longitudeI)
        val signed = me.publicKey.toByteArray() + le32(timestamp) + appData
        val payload =
            Buffer().write(me.publicKey).write(le32(timestamp)).write(me.sign(signed)).write(appData).readByteString()
        val route = if (zeroHop) MeshCoreRoute.Direct(0, ByteString.EMPTY) else flood
        return frame(MeshCoreCompanionPayload.ADVERT, route, payload)
    }

    /**
     * A DM to [peer]. [attempt] (0-3) goes into the flags, so every retry has its own ACK code; [timestamp] stays the
     * same across retries so the receiver can tell a retry from a new message.
     */
    @Suppress("LongParameterList")
    fun text(
        me: MeshCoreIdentity,
        peer: ByteString,
        secret: ByteString,
        timestamp: Long,
        attempt: Int,
        text: String,
        route: MeshCoreRoute,
        textType: Int = MeshCoreTextType.PLAIN,
    ): MeshCoreOutgoingText {
        val body = text.encodeToByteArray()
        require(body.size <= MESHCORE_MAX_TEXT_BYTES) { "text too long" }
        val plain = le32(timestamp) + byteArrayOf(((textType shl 2) or (attempt and ATTEMPT_MASK)).toByte()) + body
        val payload =
            Buffer()
                .writeByte(peer[0].toInt())
                .writeByte(me.hash)
                .write(MeshCoreCipher.encryptThenMac(secret, plain))
                .readByteString()
        return MeshCoreOutgoingText(
            frame(MeshCorePayload.TXT_MSG, route, payload),
            meshCoreTextAck(plain, me.publicKey),
        )
    }

    /** A bare ACK for [ack], sent back along [route] (direct when the sender's route is known, flood otherwise). */
    fun ack(ack: ByteString, route: MeshCoreRoute): ByteString = frame(MeshCoreCompanionPayload.ACK, route, ack)

    /**
     * The PATH answer to a flooded DM: tells [peer] the way to us ([incoming], the path the DM took) and carries the
     * [ack]. It floods, as MeshCore sends it.
     */
    fun pathReturn(
        me: MeshCoreIdentity,
        peer: ByteString,
        secret: ByteString,
        incoming: MeshCoreRoute.Direct,
        ack: ByteString,
        route: MeshCoreRoute.Flood = MeshCoreRoute.Flood(),
    ): ByteString {
        val plain =
            byteArrayOf(incoming.pathLength.toByte()) +
                incoming.path.toByteArray() +
                byteArrayOf(MeshCoreCompanionPayload.ACK.toByte()) +
                ack.toByteArray()
        val payload =
            Buffer()
                .writeByte(peer[0].toInt())
                .writeByte(me.hash)
                .write(MeshCoreCipher.encryptThenMac(secret, plain))
                .readByteString()
        return frame(MeshCorePayload.PATH, route, payload)
    }

    /**
     * A channel message as MeshCore clients send it: `"<sender>: <text>"`, encrypted with the channel key and flooded.
     */
    fun groupText(
        channel: MeshCoreChannel,
        timestamp: Long,
        sender: String,
        text: String,
        route: MeshCoreRoute.Flood = MeshCoreRoute.Flood(),
    ): ByteString {
        val body = "$sender: $text".encodeToByteArray()
        require(text.encodeToByteArray().size <= MESHCORE_MAX_TEXT_BYTES) { "text too long" }
        val plain = le32(timestamp) + byteArrayOf(0) + body
        val aesKey = channel.key.toByteArray().copyOf(CHANNEL_KEY_SIZE)
        val cipher = requireNotNull(Aes128.encryptEcb(aesKey, plain)) { "nothing to encrypt" }.toByteString()
        val mac = cipher.hmacSha256(channel.key.toByteArray().copyOf(2 * CHANNEL_KEY_SIZE).toByteString())
        val payload = Buffer().writeByte(channel.hash).write(mac.substring(0, 2)).write(cipher).readByteString()
        return frame(MeshCoreCompanionPayload.GRP_TXT, route, payload)
    }
}

/** What the virtual companion reads from a heard frame. */
sealed interface MeshCoreCompanionMessage {
    /** A DM for us from [peer]. */
    data class Text(
        val peer: ByteString,
        val timestamp: Long,
        val attempt: Int,
        val textType: Int,
        val text: String,
        /** The ACK code the sender waits for. */
        val ack: ByteString,
        /** The path it came along when it was flooded, for the PATH answer; null when it came direct. */
        val floodPath: MeshCoreRoute.Direct?,
        val pathHashSize: Int,
        /** For signed text (room server posts): the first 4 bytes of the author's public key. */
        val authorPrefix: ByteString? = null,
    ) : MeshCoreCompanionMessage

    /** Proof that a DM of ours arrived: from a bare ACK, or the ACK inside a PATH. */
    data class Ack(val ack: ByteString) : MeshCoreCompanionMessage

    /** A route to [peer] it sent back, with the ACK it carried when there was one. */
    data class Path(val peer: ByteString, val route: MeshCoreRoute.Direct, val ack: ByteString?) :
        MeshCoreCompanionMessage
}

/**
 * Reads [frame] for the virtual companion [me]: an ACK (anyone's: the code only matches what we wait for), or a TXT_MSG
 * / PATH addressed to us from one of [peers] (public key to shared secret). Null for everything else.
 */
@Suppress("ReturnCount", "CyclomaticComplexMethod")
fun readMeshCoreCompanionFrame(
    frame: ByteString,
    me: MeshCoreIdentity,
    peers: Map<ByteString, ByteString>,
): MeshCoreCompanionMessage? {
    val info = MeshCoreFrameParser.parse(frame) ?: return null
    val payload = info.payload
    if (info.payloadType == MeshCoreCompanionPayload.ACK) {
        return if (payload.size >= ACK_SIZE) MeshCoreCompanionMessage.Ack(payload.substring(0, ACK_SIZE)) else null
    }
    if (info.payloadType != MeshCorePayload.TXT_MSG && info.payloadType != MeshCorePayload.PATH) return null
    if (payload.size < 2 || (payload[0].toInt() and 0xFF) != me.hash) return null
    val sourceHash = payload[1]
    val sealed = payload.substring(2)
    val (peer, plain) =
        peers.entries
            .asSequence()
            .filter { (peer, _) -> peer[0] == sourceHash }
            .firstNotNullOfOrNull { (peer, secret) ->
                MeshCoreCipher.macThenDecrypt(secret, sealed)?.let { peer to it.toByteString() }
            } ?: return null
    return if (info.payloadType == MeshCorePayload.TXT_MSG) {
        readText(peer, plain, info)
    } else {
        readPath(peer, plain)
    }
}

private fun readText(peer: ByteString, plain: ByteString, info: MeshCoreFrameInfo): MeshCoreCompanionMessage? {
    if (plain.size <= TEXT_AT) return null
    var end = plain.size
    while (end > TEXT_AT && plain[end - 1].toInt() == 0) end--
    val flags = plain[4].toInt() and 0xFF
    val unpadded = plain.substring(0, end).toByteArray()
    val flooded = info.routeType == 0 || info.routeType == ROUTE_FLOOD
    val pathLength = ((info.pathHashSize - 1) shl PATH_SIZE_SHIFT) or info.pathHashes.size
    val signed = flags shr 2 == MeshCoreTextType.SIGNED && end >= TEXT_AT + AUTHOR_PREFIX_SIZE
    val textAt = if (signed) TEXT_AT + AUTHOR_PREFIX_SIZE else TEXT_AT
    return MeshCoreCompanionMessage.Text(
        peer = peer,
        timestamp = readLe32(plain, 0),
        attempt = flags and ATTEMPT_MASK,
        textType = flags shr 2,
        text = plain.substring(textAt, end).utf8(),
        authorPrefix = if (signed) plain.substring(TEXT_AT, TEXT_AT + AUTHOR_PREFIX_SIZE) else null,
        ack = meshCoreTextAck(unpadded, peer),
        floodPath =
        if (flooded) {
            MeshCoreRoute.Direct(pathLength, info.pathHashes.fold(ByteString.EMPTY) { a, b -> a.concat(b) })
        } else {
            null
        },
        pathHashSize = info.pathHashSize,
    )
}

private fun ByteString.concat(other: ByteString): ByteString = Buffer().write(this).write(other).readByteString()

@Suppress("ReturnCount")
private fun readPath(peer: ByteString, plain: ByteString): MeshCoreCompanionMessage? {
    if (plain.size == 0) return null
    val pathLength = plain[0].toInt() and 0xFF
    if (pathLength shr PATH_SIZE_SHIFT == 3) return null
    val pathBytes = (pathLength and PATH_COUNT_MASK) * ((pathLength shr PATH_SIZE_SHIFT) + 1)
    if (1 + pathBytes > plain.size) return null
    val route = MeshCoreRoute.Direct(pathLength, plain.substring(1, 1 + pathBytes))
    val extraAt = 1 + pathBytes
    val ack =
        if (extraAt + 1 + ACK_SIZE <= plain.size && (plain[extraAt].toInt() and 0x0F) == MeshCoreCompanionPayload.ACK) {
            plain.substring(extraAt + 1, extraAt + 1 + ACK_SIZE)
        } else {
            null
        }
    return MeshCoreCompanionMessage.Path(peer, route, ack)
}

/** True when the advert in [payload] (an ADVERT frame's payload) carries a valid signature by its own key. */
fun isMeshCoreAdvertSigned(payload: ByteString): Boolean {
    if (payload.size <= ADVERT_APP_DATA_AT) return false
    val publicKey = payload.substring(0, MeshCoreIdentity.KEY_SIZE)
    val signed =
        payload.substring(0, ADVERT_SIGNATURE_AT).toByteArray() + payload.substring(ADVERT_APP_DATA_AT).toByteArray()
    val signature = payload.substring(ADVERT_SIGNATURE_AT, ADVERT_SIGNATURE_AT + SIGNATURE_SIZE)
    return verifyMeshCoreSignature(publicKey, signed, signature)
}
