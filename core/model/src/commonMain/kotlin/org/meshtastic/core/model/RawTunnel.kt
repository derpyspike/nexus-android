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
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import org.meshtastic.core.common.util.formatString

/** The frame families the Nexus raw tunnel forwards to the phone. */
enum class RawTunnelKind(val wireValue: Int) {
    MESHCORE(1),
    RNODE(2),

    /** OxiMesh only, node to phone: a batch of ADS-B aircraft frames, see [AdsbBatch]. */
    ADSB(3),
    ;

    companion object {
        fun fromWire(value: Int): RawTunnelKind? = entries.firstOrNull { it.wireValue == value }
    }
}

private val JRAW_MAGIC = "JRAW".encodeUtf8()
private const val JRAW_VERSION = 1
private const val JRAW_HEADER_LEN = 9
private const val MAX_CHUNKS = 2

/** One chunk of a raw frame, as carried inside a MeshPacket's encrypted field. */
data class RawTunnelChunk(
    val kind: RawTunnelKind,
    val sequence: Int,
    val index: Int,
    val count: Int,
    val bytes: ByteString,
)

/** Returns null for ordinary encrypted Meshtastic traffic; malformed JRAW chunks are also rejected. */
@Suppress("ReturnCount")
fun parseRawTunnelChunk(encrypted: ByteString?): RawTunnelChunk? {
    if (encrypted == null || encrypted.size < JRAW_HEADER_LEN) return null
    if (!encrypted.startsWith(JRAW_MAGIC)) return null
    if (encrypted[4].toInt() and 0xFF != JRAW_VERSION) return null
    val kind = RawTunnelKind.fromWire(encrypted[5].toInt() and 0xFF) ?: return null
    val sequence = encrypted[6].toInt() and 0xFF
    val index = encrypted[7].toInt() and 0xFF
    val count = encrypted[8].toInt() and 0xFF
    if (count == 0 || count > MAX_CHUNKS || index >= count) return null
    return RawTunnelChunk(
        kind = kind,
        sequence = sequence,
        index = index,
        count = count,
        bytes = encrypted.substring(JRAW_HEADER_LEN),
    )
}

private const val CHUNK_SIZE = 256 - JRAW_HEADER_LEN

/**
 * [frame] cut into the `MeshPacket.encrypted` payloads that hand it to the connected radio for sending: the reverse of
 * [parseRawTunnelChunk]. [sequence] (1-255) ties the chunks of one frame together. Empty for an empty frame or one
 * larger than two chunks.
 */
fun encodeRawTunnelChunks(kind: RawTunnelKind, sequence: Int, frame: ByteString): List<ByteString> {
    if (frame.size == 0 || frame.size > CHUNK_SIZE * MAX_CHUNKS) return emptyList()
    val count = (frame.size + CHUNK_SIZE - 1) / CHUNK_SIZE
    return (0 until count).map { index ->
        val start = index * CHUNK_SIZE
        val end = minOf(start + CHUNK_SIZE, frame.size)
        val header =
            JRAW_MAGIC.toByteArray() +
                byteArrayOf(
                    JRAW_VERSION.toByte(),
                    kind.wireValue.toByte(),
                    sequence.toByte(),
                    index.toByte(),
                    count.toByte(),
                )
        (header + frame.substring(start, end).toByteArray()).toByteString()
    }
}

/** A fully reassembled raw tunnel frame, with the enclosing MeshPacket's receive metadata. */
data class RawTunnelFrame(
    val kind: RawTunnelKind,
    val sequence: Int,
    val frame: ByteString,
    val receivedDate: Long,
    val rssi: Int?,
    val snr: Float?,
    val frequencyError: Float?,
    val codingRate: Int?,
    /**
     * Raw Nexus `rx_sf_tier` (tag 68): spreading factor and TIER detector, see [org.meshtastic.core.model.RxSfTier].
     */
    val sfTier: Int? = null,
    val fromNum: Int,
    val channel: Int,
)

/** The parts of a MeshCore frame the app can use without the MeshCore crypto keys. */
data class MeshCoreFrameInfo(
    val routeType: Int,
    val payloadType: Int,
    val pathHashSize: Int,
    val pathHashes: List<ByteString>,
    val payload: ByteString,
    val senderHash: ByteString?,
    val destinationHash: ByteString?,
    val channelHash: Int?,
    val publicKey: ByteString?,
    val nodeName: String?,
    val nodeType: Int?,
    val advertTimestamp: Long?,
    /** Position from an ADVERT in microdegrees; null when the advert carries none. */
    val latitudeI: Int? = null,
    val longitudeI: Int? = null,
    /** First transport code (the region's) of a transport-routed frame, little-endian; null for other routes. */
    val transportCode: Int? = null,
) {
    val pathHex: String
        get() = pathHashes.joinToString("") { it.hex() }
}

/** Parses the MeshCore frame as forwarded by the raw tunnel. Returns null for an unrecognised or truncated frame. */
object MeshCoreFrameParser {
    private const val HEADER_VERSION_MASK = 0xC0
    private const val ROUTE_MASK = 0x03
    private const val PAYLOAD_MASK = 0x0F
    private const val PATH_MODE_RESERVED = 3
    private const val PATH_COUNT_MASK = 0x3F
    private const val ADVERT_APP_DATA_AT = 32 + 4 + 64
    private const val ADVERT_POSITION = 0x10
    private const val ADVERT_FEATURES_1 = 0x20
    private const val ADVERT_FEATURES_2 = 0x40
    private const val ADVERT_HAS_NAME = 0x80

    private const val PAYLOAD_TXT_MSG = 0x02
    private const val PAYLOAD_ADVERT = 0x04
    private const val PAYLOAD_GRP_TXT = 0x05
    private const val PAYLOAD_PATH = 0x08

    @Suppress("LongMethod", "ReturnCount")
    fun parse(frame: ByteString): MeshCoreFrameInfo? {
        if (frame.size < 2) return null
        val header = frame[0].toInt() and 0xFF
        if (header and HEADER_VERSION_MASK != 0) return null
        val route = header and ROUTE_MASK
        val payloadType = (header shr 2) and PAYLOAD_MASK

        var offset = 1
        var transportCode: Int? = null
        if (route == 0 || route == 3) {
            if (offset + 4 > frame.size) return null
            transportCode = (frame[1].toInt() and 0xFF) or ((frame[2].toInt() and 0xFF) shl 8)
            offset += 4
        }
        if (offset >= frame.size) return null
        val pathLenByte = frame[offset++].toInt() and 0xFF
        if ((pathLenByte shr 6) == PATH_MODE_RESERVED) return null
        val hashSize = (pathLenByte shr 6) + 1
        val hashCount = pathLenByte and PATH_COUNT_MASK
        val pathBytes = hashCount * hashSize
        if (offset + pathBytes > frame.size) return null
        val pathHashes =
            (0 until hashCount).map { index ->
                val start = offset + index * hashSize
                frame.substring(start, start + hashSize)
            }
        offset += pathBytes
        if (offset > frame.size) return null
        val payload = frame.substring(offset)

        var senderHash: ByteString? = null
        var destinationHash: ByteString? = null
        var channelHash: Int? = null
        var publicKey: ByteString? = null
        var name: String? = null
        var nodeType: Int? = null
        var advertTimestamp: Long? = null
        var latitudeI: Int? = null
        var longitudeI: Int? = null

        when (payloadType) {
            PAYLOAD_TXT_MSG,
            PAYLOAD_PATH,
            -> {
                if (payload.size >= 2) {
                    destinationHash = payload.substring(0, 1)
                    senderHash = payload.substring(1, 2)
                }
            }

            PAYLOAD_GRP_TXT -> if (payload.size >= 1) channelHash = payload[0].toInt() and 0xFF

            PAYLOAD_ADVERT -> {
                if (payload.size > ADVERT_APP_DATA_AT) {
                    val flags = payload[ADVERT_APP_DATA_AT].toInt() and 0xFF
                    nodeType = flags and 0x0F
                    advertTimestamp = readLe32(payload, 32)
                    var at = ADVERT_APP_DATA_AT + 1
                    if (flags and ADVERT_POSITION != 0) {
                        if (at + 8 <= payload.size) {
                            latitudeI = readLe32(payload, at).toInt()
                            longitudeI = readLe32(payload, at + 4).toInt()
                        }
                        at += 8
                    }
                    if (flags and ADVERT_FEATURES_1 != 0) at += 2
                    if (flags and ADVERT_FEATURES_2 != 0) at += 2
                    if (flags and ADVERT_HAS_NAME != 0 && at < payload.size) {
                        name = payload.substring(at).utf8().trim().takeIf { it.isNotEmpty() }
                    }
                    publicKey = payload.substring(0, 32)
                    senderHash = publicKey.substring(0, hashSize.coerceAtMost(publicKey.size))
                }
            }
        }

        return MeshCoreFrameInfo(
            routeType = route,
            payloadType = payloadType,
            pathHashSize = hashSize,
            pathHashes = pathHashes,
            payload = payload,
            senderHash = senderHash,
            destinationHash = destinationHash,
            channelHash = channelHash,
            publicKey = publicKey,
            nodeName = name,
            nodeType = nodeType,
            advertTimestamp = advertTimestamp,
            latitudeI = latitudeI,
            longitudeI = longitudeI,
            transportCode = transportCode,
        )
    }

    private fun readLe32(bytes: ByteString, offset: Int): Long {
        if (offset + 4 > bytes.size) return 0
        return (bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
    }
}

/** A raw tunnel frame stored in the JenCore packet log. */
data class RawTunnelPacket(
    val uuid: String,
    val logUuid: String?,
    val receivedDate: Long,
    val kind: RawTunnelKind,
    val sequence: Int,
    val frame: ByteString,
    val meshCore: MeshCoreFrameInfo?,
    val rssi: Int?,
    val snr: Float?,
    val frequencyError: Float?,
    val codingRate: Int?,
    /**
     * Raw Nexus `rx_sf_tier` (tag 68): spreading factor and TIER detector, see [org.meshtastic.core.model.RxSfTier].
     */
    val sfTier: Int? = null,
    val fromNum: Int,
    val channel: Int,
)

/** The latest ADVERT seen for one MeshCore public key. */
data class RawTunnelContact(
    val publicKey: ByteString,
    val name: String,
    val nodeType: Int?,
    val lastHeard: Long,
    val senderHash: ByteString?,
    val pathHashes: List<ByteString>,
    val rssi: Int?,
    val snr: Float?,
    /** Bytes per path hash the advert was routed with (1, 2 or 3); null for a contact stored before this was kept. */
    val hashSize: Int? = null,
    /** MeshCore route type of the advert, see [meshCoreRouteName]. */
    val routeType: Int? = null,
    /** The sender's own clock when it built the advert, in epoch seconds. */
    val advertTimestamp: Long? = null,
    /** Advertised position in microdegrees. */
    val latitudeI: Int? = null,
    val longitudeI: Int? = null,
) {
    /**
     * Seconds the sender's clock is ahead of ours (negative when behind), measured when the advert arrived. It includes
     * the advert's travel time, so a few seconds either way mean nothing.
     */
    val clockOffsetSeconds: Long?
        get() = advertTimestamp?.let { it - lastHeard / MILLIS_PER_SECOND }

    /** Advertised position in degrees. 0,0 is what a node with no position set sends, so it counts as none. */
    val position: Pair<Double, Double>?
        get() {
            val lat = latitudeI ?: return null
            val lon = longitudeI ?: return null
            if (lat == 0 && lon == 0) return null
            val latitude = lat / MICRODEGREES
            val longitude = lon / MICRODEGREES
            val valid = latitude in -MAX_LATITUDE..MAX_LATITUDE && longitude in -MAX_LONGITUDE..MAX_LONGITUDE
            return if (valid) latitude to longitude else null
        }

    /** True when the advert carried coordinates that cannot be a place on Earth. */
    val hasInvalidPosition: Boolean
        get() = latitudeI != null && longitudeI != null && !(latitudeI == 0 && longitudeI == 0) && position == null
}

private const val MILLIS_PER_SECOND = 1000L
private const val MICRODEGREES = 1_000_000.0
private const val MAX_LATITUDE = 90.0
private const val MAX_LONGITUDE = 180.0

fun meshCorePayloadName(type: Int): String = when (type) {
    0x00 -> "REQ"
    0x01 -> "RESPONSE"
    0x02 -> "TXT_MSG"
    0x03 -> "ACK"
    0x04 -> "ADVERT"
    0x05 -> "GRP_TXT"
    0x06 -> "GRP_DATA"
    0x07 -> "ANON_REQ"
    0x08 -> "PATH"
    0x09 -> "TRACE"
    0x0A -> "MULTIPART"
    0x0B -> "CONTROL"
    0x0F -> "RAW_CUSTOM"
    else -> formatString("0x%02X", type)
}

fun meshCoreNodeTypeName(type: Int?): String = when (type) {
    1 -> "Chat"
    2 -> "Repeater"
    3 -> "Room"
    4 -> "Sensor"
    null -> "Unknown"
    else -> formatString("0x%02X", type)
}

fun meshCoreRouteName(type: Int): String = when (type) {
    0 -> "transport-flood"
    1 -> "flood"
    2 -> "direct"
    3 -> "transport-direct"
    else -> "route-$type"
}
