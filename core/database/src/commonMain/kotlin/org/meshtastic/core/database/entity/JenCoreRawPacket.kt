/*
 * Copyright (c) 2026 Meshtastic LLC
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
import okio.ByteString.Companion.toByteString
import org.meshtastic.core.model.MeshCoreFrameParser
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.RawTunnelPacket

/** One reassembled JRAW frame, with the MeshCore fields the app can read without the mesh key. */
@Entity(
    tableName = "jencore_raw_packet",
    indices = [Index(value = ["received_date"]), Index(value = ["public_key"]), Index(value = ["payload_type"])],
)
data class JenCoreRawPacket(
    @PrimaryKey val uuid: String,
    @ColumnInfo(name = "log_uuid") val logUuid: String?,
    @ColumnInfo(name = "received_date") val receivedDate: Long,
    @ColumnInfo(name = "type") val type: Int,
    @ColumnInfo(name = "sequence") val sequence: Int,
    @ColumnInfo(name = "frame", typeAffinity = ColumnInfo.BLOB) val frame: ByteArray,
    @ColumnInfo(name = "rssi") val rssi: Int? = null,
    @ColumnInfo(name = "snr") val snr: Float? = null,
    @ColumnInfo(name = "frequency_error") val frequencyError: Float? = null,
    @ColumnInfo(name = "coding_rate") val codingRate: Int? = null,
    @ColumnInfo(name = "from_num") val fromNum: Int = 0,
    @ColumnInfo(name = "channel") val channel: Int = 0,
    @ColumnInfo(name = "route_type") val routeType: Int? = null,
    @ColumnInfo(name = "payload_type") val payloadType: Int? = null,
    @ColumnInfo(name = "path_hex") val pathHex: String? = null,
    @ColumnInfo(name = "sender_hash") val senderHash: String? = null,
    @ColumnInfo(name = "destination_hash") val destinationHash: String? = null,
    @ColumnInfo(name = "channel_hash") val channelHash: Int? = null,
    @ColumnInfo(name = "node_name") val nodeName: String? = null,
    @ColumnInfo(name = "public_key", typeAffinity = ColumnInfo.BLOB) val publicKey: ByteArray? = null,
    @ColumnInfo(name = "node_type") val nodeType: Int? = null,
    @ColumnInfo(name = "advert_timestamp") val advertTimestamp: Long? = null,
)

fun RawTunnelPacket.asEntity(): JenCoreRawPacket = JenCoreRawPacket(
    uuid = uuid,
    logUuid = logUuid,
    receivedDate = receivedDate,
    type = kind.wireValue,
    sequence = sequence,
    frame = frame.toByteArray(),
    rssi = rssi,
    snr = snr,
    frequencyError = frequencyError,
    codingRate = codingRate,
    fromNum = fromNum,
    channel = channel,
    routeType = meshCore?.routeType,
    payloadType = meshCore?.payloadType,
    pathHex = meshCore?.pathHex,
    senderHash = meshCore?.senderHash?.hex(),
    destinationHash = meshCore?.destinationHash?.hex(),
    channelHash = meshCore?.channelHash,
    nodeName = meshCore?.nodeName,
    publicKey = meshCore?.publicKey?.toByteArray(),
    nodeType = meshCore?.nodeType,
    advertTimestamp = meshCore?.advertTimestamp,
)

fun JenCoreRawPacket.asExternalModel(): RawTunnelPacket {
    val frameBytes = frame.toByteString()
    return RawTunnelPacket(
        uuid = uuid,
        logUuid = logUuid,
        receivedDate = receivedDate,
        kind = RawTunnelKind.fromWire(type) ?: RawTunnelKind.MESHCORE,
        sequence = sequence,
        frame = frameBytes,
        meshCore = if (type == RawTunnelKind.MESHCORE.wireValue) MeshCoreFrameParser.parse(frameBytes) else null,
        rssi = rssi,
        snr = snr,
        frequencyError = frequencyError,
        codingRate = codingRate,
        fromNum = fromNum,
        channel = channel,
    )
}

fun JenCoreRawPacket.asRawTunnelContact(): RawTunnelContact? {
    val key = publicKey?.toByteString() ?: return null
    val frameBytes = frame.toByteString()
    val parsed = MeshCoreFrameParser.parse(frameBytes)
    return RawTunnelContact(
        publicKey = key,
        name = nodeName ?: "Unknown",
        nodeType = nodeType,
        lastHeard = receivedDate,
        senderHash = parsed?.senderHash,
        pathHashes = parsed?.pathHashes.orEmpty(),
        rssi = rssi,
        snr = snr,
    )
}
