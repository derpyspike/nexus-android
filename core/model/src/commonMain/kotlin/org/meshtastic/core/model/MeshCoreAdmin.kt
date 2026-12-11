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

/** How a frame to a repeater travels: flooded with a hash width, or along a known path. */
sealed interface MeshCoreRoute {
    /**
     * Flooded; every repeater appends its [hashSize]-byte hash. With a [region] it is a transport flood carrying that
     * region's code, so only repeaters in the region pass it on.
     */
    data class Flood(val hashSize: Int = 1, val region: MeshCoreRegion? = null) : MeshCoreRoute

    /** Along [path], `count` hashes of `hashSize` bytes each as the path length byte says, nearest repeater first. */
    data class Direct(val pathLength: Int, val path: ByteString) : MeshCoreRoute {
        val hops: Int
            get() = pathLength and PATH_COUNT_MASK

        val hashSize: Int
            get() = (pathLength shr PATH_SIZE_SHIFT) + 1
    }
}

private const val PATH_COUNT_MASK = 0x3F
private const val PATH_SIZE_SHIFT = 6
private const val ROUTE_TRANSPORT_FLOOD = 0
private const val ROUTE_FLOOD = 1
private const val ROUTE_DIRECT = 2

/**
 * Header, transport codes for a scoped flood (the region's code, then 0), and the empty path's length byte. The code
 * covers the payload type and the payload, as MeshCore `TransportKey::calcTransportCode` makes it.
 */
internal fun writeFloodHeader(buffer: Buffer, payloadType: Int, route: MeshCoreRoute.Flood, payload: ByteString) {
    val region = route.region
    buffer.writeByte((payloadType shl 2) or (if (region != null) ROUTE_TRANSPORT_FLOOD else ROUTE_FLOOD))
    if (region != null) {
        buffer.writeShortLe(region.transportCode(payloadType, payload))
        buffer.writeShortLe(0)
    }
    buffer.writeByte((route.hashSize.coerceIn(1, 3) - 1) shl PATH_SIZE_SHIFT)
}

/** MeshCore payload types the remote admin uses. */
object MeshCorePayload {
    const val REQ = 0x00
    const val RESPONSE = 0x01
    const val TXT_MSG = 0x02
    const val ANON_REQ = 0x07
    const val PATH = 0x08
}

/** Request types a repeater or room server answers. */
object MeshCoreRequest {
    const val GET_STATUS = 0x01
    const val GET_TELEMETRY = 0x03
    const val GET_NEIGHBOURS = 0x06

    /** Firmware version, name and owner text; firmware level 2 and newer only. */
    const val GET_OWNER_INFO = 0x07
}

/** The text type MeshCore clients use for remote CLI commands and their answers. */
const val MESHCORE_TXT_TYPE_CLI = 1

/** The largest MeshCore payload, which caps what a frame can carry. */
const val MESHCORE_MAX_PAYLOAD = 184

/** Longest CLI command, in UTF-8 bytes, that still fits one frame with room to spare. */
const val MESHCORE_MAX_CLI_BYTES = 160

private const val PASSWORD_MAX_BYTES = 15
private const val SOURCE_HASH_SIZE = 1

/** Builds the frames the app sends to a repeater or room server as its own MeshCore client. */
object MeshCoreAdminFrames {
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

    private fun le32(value: Long): ByteArray =
        byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())

    /** `[dest hash][source hash][MAC][ciphertext]`: a datagram to a peer we already share a secret with. */
    private fun datagram(
        payloadType: Int,
        me: MeshCoreIdentity,
        peer: ByteString,
        secret: ByteString,
        plain: ByteArray,
        route: MeshCoreRoute,
    ): ByteString {
        val payload =
            Buffer()
                .writeByte(peer[0].toInt())
                .write(me.publicKey.substring(0, SOURCE_HASH_SIZE))
                .write(MeshCoreCipher.encryptThenMac(secret, plain))
                .readByteString()
        require(payload.size <= MESHCORE_MAX_PAYLOAD) { "payload too long" }
        return frame(payloadType, route, payload)
    }

    /**
     * A login (ANON_REQ) to [peer]: our whole public key travels in the clear so the peer can work out the secret.
     * [roomServer] adds the "posts since" time a room server expects, set to [timestamp] so no old posts are pushed.
     * The password is cut to 15 bytes, the most MeshCore clients send; an empty one asks a repeater that already knows
     * us to let us back in.
     */
    fun login(
        me: MeshCoreIdentity,
        peer: ByteString,
        secret: ByteString,
        timestamp: Long,
        password: String,
        roomServer: Boolean,
        route: MeshCoreRoute = MeshCoreRoute.Flood(),
    ): ByteString {
        val passwordBytes = password.encodeToByteArray().let { it.copyOf(minOf(it.size, PASSWORD_MAX_BYTES)) }
        val plain = le32(timestamp) + (if (roomServer) le32(timestamp) else ByteArray(0)) + passwordBytes
        val payload =
            Buffer()
                .writeByte(peer[0].toInt())
                .write(me.publicKey)
                .write(MeshCoreCipher.encryptThenMac(secret, plain))
                .readByteString()
        return frame(MeshCorePayload.ANON_REQ, route, payload)
    }

    /**
     * A request such as [MeshCoreRequest.GET_STATUS], with any [extra] bytes the request type reads after it; the
     * answer echoes [timestamp] as its tag.
     */
    @Suppress("LongParameterList")
    fun request(
        me: MeshCoreIdentity,
        peer: ByteString,
        secret: ByteString,
        timestamp: Long,
        requestType: Int,
        route: MeshCoreRoute,
        extra: ByteArray = ByteArray(0),
    ): ByteString = datagram(
        MeshCorePayload.REQ,
        me,
        peer,
        secret,
        le32(timestamp) + byteArrayOf(requestType.toByte()) + extra,
        route,
    )

    /** A CLI command. It gets no acknowledgement; the answer, if any, comes back as CLI text. */
    fun cli(
        me: MeshCoreIdentity,
        peer: ByteString,
        secret: ByteString,
        timestamp: Long,
        command: String,
        route: MeshCoreRoute,
    ): ByteString {
        val text = command.encodeToByteArray()
        require(text.size <= MESHCORE_MAX_CLI_BYTES) { "command too long" }
        val plain = le32(timestamp) + byteArrayOf((MESHCORE_TXT_TYPE_CLI shl 2).toByte()) + text
        return datagram(MeshCorePayload.TXT_MSG, me, peer, secret, plain, route)
    }
}

/** A frame for us from a peer we share a secret with, decrypted. */
sealed interface MeshCoreAdminMessage {
    /** The peer's public key. */
    val peer: ByteString

    /**
     * A RESPONSE, sent on its own or inside a PATH. [data] is the plaintext with MeshCore's zero padding: a login
     * answer, or the [tag] of the request it answers followed by the answer itself.
     */
    data class Response(override val peer: ByteString, val data: ByteString, val learnedRoute: MeshCoreRoute.Direct?) :
        MeshCoreAdminMessage {
        val tag: Long
            get() = readLe32(data, 0)
    }

    /** CLI output, or a plain text message. */
    data class Text(override val peer: ByteString, val timestamp: Long, val textType: Int, val text: String) :
        MeshCoreAdminMessage

    /** A PATH carrying nothing we use, but a route to the peer all the same. */
    data class PathOnly(override val peer: ByteString, val learnedRoute: MeshCoreRoute.Direct) : MeshCoreAdminMessage
}

private fun readLe32(bytes: ByteString, offset: Int): Long {
    if (offset + 4 > bytes.size) return 0
    return (bytes[offset].toLong() and 0xFF) or
        ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
        ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
        ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}

private const val TEXT_TYPE_AT = 4
private const val TEXT_AT = 5

/**
 * Reads [frame] when it is a RESPONSE, TXT_MSG or PATH addressed to [me] from one of [peers] (public key to shared
 * secret). A 1-byte source hash can match several peers, so each candidate is tried and the MAC decides. Null for
 * everything else, including frames for other nodes and frames whose MAC fits no peer.
 */
@Suppress("ReturnCount")
fun readMeshCoreAdminFrame(
    frame: ByteString,
    me: MeshCoreIdentity,
    peers: Map<ByteString, ByteString>,
): MeshCoreAdminMessage? {
    val info = MeshCoreFrameParser.parse(frame) ?: return null
    val type = info.payloadType
    if (type != MeshCorePayload.RESPONSE && type != MeshCorePayload.TXT_MSG && type != MeshCorePayload.PATH) return null
    val payload = info.payload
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
    return when (type) {
        MeshCorePayload.RESPONSE -> MeshCoreAdminMessage.Response(peer, plain, learnedRoute = null)
        MeshCorePayload.TXT_MSG -> readText(peer, plain)
        else -> readPath(peer, plain)
    }
}

private fun readText(peer: ByteString, plain: ByteString): MeshCoreAdminMessage? {
    if (plain.size <= TEXT_AT) return null
    var end = plain.size
    while (end > TEXT_AT && plain[end - 1].toInt() == 0) end--
    return MeshCoreAdminMessage.Text(
        peer = peer,
        timestamp = readLe32(plain, 0),
        textType = (plain[TEXT_TYPE_AT].toInt() and 0xFF) shr 2,
        text = plain.substring(TEXT_AT, end).utf8(),
    )
}

@Suppress("ReturnCount")
private fun readPath(peer: ByteString, plain: ByteString): MeshCoreAdminMessage? {
    if (plain.size == 0) return null
    val pathLength = plain[0].toInt() and 0xFF
    if (pathLength shr PATH_SIZE_SHIFT == 3) return null
    val pathBytes = (pathLength and PATH_COUNT_MASK) * ((pathLength shr PATH_SIZE_SHIFT) + 1)
    if (1 + pathBytes > plain.size) return null
    val route = MeshCoreRoute.Direct(pathLength, plain.substring(1, 1 + pathBytes))
    val extraAt = 1 + pathBytes
    if (extraAt >= plain.size) return MeshCoreAdminMessage.PathOnly(peer, route)
    val extraType = plain[extraAt].toInt() and 0x0F
    return if (extraType == MeshCorePayload.RESPONSE) {
        MeshCoreAdminMessage.Response(peer, plain.substring(extraAt + 1), route)
    } else {
        MeshCoreAdminMessage.PathOnly(peer, route)
    }
}

/** The answer to a login. */
data class MeshCoreLoginReply(
    /** The peer's clock when it answered, in epoch seconds. */
    val serverTime: Long,
    val isAdmin: Boolean,
    /** MeshCore permission byte; the low two bits are the role (0 guest, 1 read-only, 2 read-write, 3 admin). */
    val permissions: Int,
    /** The peer's firmware level (repeater 2, room server 1); null from firmware too old to send it. */
    val firmwareLevel: Int?,
)

private const val LOGIN_OK = 0
private const val LOGIN_REPLY_MIN = 8
private const val LOGIN_LEVEL_AT = 12

/** [data] read as a login answer, or null when it is not one. Old firmware answered "OK" at offset 4. */
@Suppress("ReturnCount")
fun readMeshCoreLoginReply(data: ByteString): MeshCoreLoginReply? {
    if (data.size < LOGIN_REPLY_MIN) return null
    val legacy = data.size >= 6 && data[4] == 'O'.code.toByte() && data[5] == 'K'.code.toByte()
    if (!legacy && data[4].toInt() != LOGIN_OK) return null
    return MeshCoreLoginReply(
        serverTime = readLe32(data, 0),
        isAdmin = !legacy && data[6].toInt() == 1,
        permissions = if (legacy) 0 else data[7].toInt() and 0xFF,
        firmwareLevel = if (!legacy && data.size > LOGIN_LEVEL_AT) data[LOGIN_LEVEL_AT].toInt() and 0xFF else null,
    )
}

/** A repeater's answer to [MeshCoreRequest.GET_STATUS] (MeshCore `RepeaterStats`, 56 bytes, little-endian). */
data class MeshCoreRepeaterStatus(
    val batteryMillivolts: Int,
    val txQueueLength: Int,
    val noiseFloor: Int,
    val lastRssi: Int,
    val packetsReceived: Long,
    val packetsSent: Long,
    val airTimeSeconds: Long,
    val uptimeSeconds: Long,
    val sentFlood: Long,
    val sentDirect: Long,
    val receivedFlood: Long,
    val receivedDirect: Long,
    val errorFlags: Int,
    /** Last SNR in dB. */
    val lastSnr: Float,
    val directDuplicates: Int,
    val floodDuplicates: Int,
    val receiveAirTimeSeconds: Long,
    val receiveErrors: Long,
) {
    companion object {
        const val SIZE = 56
        private const val SNR_SCALE = 4f

        /** Reads the status after the 4-byte tag of a RESPONSE; null when fewer than [SIZE] bytes follow it. */
        fun read(response: ByteString): MeshCoreRepeaterStatus? {
            if (response.size < 4 + SIZE) return null
            val b = Buffer().write(response.substring(4, 4 + SIZE))
            fun u16() = b.readShortLe().toInt() and 0xFFFF
            fun s16() = b.readShortLe().toInt()
            fun u32() = b.readIntLe().toLong() and 0xFFFFFFFFL
            return MeshCoreRepeaterStatus(
                batteryMillivolts = u16(),
                txQueueLength = u16(),
                noiseFloor = s16(),
                lastRssi = s16(),
                packetsReceived = u32(),
                packetsSent = u32(),
                airTimeSeconds = u32(),
                uptimeSeconds = u32(),
                sentFlood = u32(),
                sentDirect = u32(),
                receivedFlood = u32(),
                receivedDirect = u32(),
                errorFlags = u16(),
                lastSnr = s16() / SNR_SCALE,
                directDuplicates = u16(),
                floodDuplicates = u16(),
                receiveAirTimeSeconds = u32(),
                receiveErrors = u32(),
            )
        }
    }
}
