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
package org.meshtastic.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.MeshCoreFrameInfo
import org.meshtastic.core.model.RawTunnelContact

/**
 * One MeshCore contact, keyed by its public key and refreshed by every ADVERT heard through the raw tunnel.
 *
 * Kept apart from [JenCoreRawPacket] so pruning the packet log does not forget contacts. [lastHeard] is the phone's
 * clock, not the radio's, so the newest-first order and the row cap cannot be skewed by a radio with a wrong clock.
 */
@Entity(tableName = "jencore_contact", indices = [Index(value = ["last_heard"])])
data class JenCoreContact(
    /** Lowercase hex of the 32-byte public key. */
    @PrimaryKey @ColumnInfo(name = "public_key") val publicKey: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "node_type") val nodeType: Int? = null,
    @ColumnInfo(name = "last_heard") val lastHeard: Long,
    @ColumnInfo(name = "sender_hash") val senderHash: String? = null,
    /** Concatenated path hashes of the ADVERT, each [pathHashSize] bytes; null when the path is unknown. */
    @ColumnInfo(name = "path_hex") val pathHex: String? = null,
    @ColumnInfo(name = "path_hash_size") val pathHashSize: Int? = null,
    @ColumnInfo(name = "rssi") val rssi: Int? = null,
    @ColumnInfo(name = "snr") val snr: Float? = null,
    /** Bytes per path hash of the ADVERT, kept even when the path is empty. Null on rows older than schema 79. */
    @ColumnInfo(name = "hash_size") val hashSize: Int? = null,
    @ColumnInfo(name = "route_type") val routeType: Int? = null,
    /** The sender's clock when it built the ADVERT, epoch seconds. */
    @ColumnInfo(name = "advert_timestamp") val advertTimestamp: Long? = null,
    /** Advertised position in microdegrees. */
    @ColumnInfo(name = "latitude_i") val latitudeI: Int? = null,
    @ColumnInfo(name = "longitude_i") val longitudeI: Int? = null,
)

/** The contact an ADVERT frame describes, or null for any frame that carries no public key. */
fun MeshCoreFrameInfo.asContactEntity(lastHeard: Long, rssi: Int?, snr: Float?): JenCoreContact? {
    val key = publicKey ?: return null
    return JenCoreContact(
        publicKey = key.hex(),
        name = nodeName ?: UNKNOWN_CONTACT_NAME,
        nodeType = nodeType,
        lastHeard = lastHeard,
        senderHash = senderHash?.hex(),
        pathHex = pathHex.takeIf { pathHashes.isNotEmpty() },
        pathHashSize = pathHashSize.takeIf { pathHashes.isNotEmpty() },
        rssi = rssi,
        snr = snr,
        hashSize = pathHashSize,
        routeType = routeType,
        advertTimestamp = advertTimestamp,
        latitudeI = latitudeI,
        longitudeI = longitudeI,
    )
}

fun JenCoreContact.asExternalModel(): RawTunnelContact? {
    val key = publicKey.decodeHexOrNull() ?: return null
    val hashChars = (pathHashSize ?: 0) * HEX_CHARS_PER_BYTE
    val path =
        if (hashChars > 0 && pathHex != null && pathHex.length % hashChars == 0) {
            pathHex.chunked(hashChars).mapNotNull { it.decodeHexOrNull() }
        } else {
            emptyList()
        }
    return RawTunnelContact(
        publicKey = key,
        name = name,
        nodeType = nodeType,
        lastHeard = lastHeard,
        senderHash = senderHash?.decodeHexOrNull(),
        pathHashes = path,
        rssi = rssi,
        snr = snr,
        hashSize = hashSize ?: pathHashSize,
        routeType = routeType,
        advertTimestamp = advertTimestamp,
        latitudeI = latitudeI,
        longitudeI = longitudeI,
    )
}

// A row written by the 75 -> 76 backfill or by a future build is still just text: never let it throw into a Flow.
private fun String.decodeHexOrNull(): ByteString? {
    val isHex = length % HEX_CHARS_PER_BYTE == 0 && all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    return if (isHex) decodeHex() else null
}

private const val HEX_CHARS_PER_BYTE = 2
internal const val UNKNOWN_CONTACT_NAME = "Unknown"
