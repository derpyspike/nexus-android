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
/*
 * Modified by Jentastic contributors in 2026; the git history has the details.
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
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.Ignore
import androidx.room3.Index
import androidx.room3.PrimaryKey
import co.touchlab.kermit.Logger
import org.meshtastic.core.model.util.decodeOrNull
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.MyNodeInfo
import org.meshtastic.proto.NodeInfo
import org.meshtastic.proto.Position
import org.meshtastic.core.model.MeshLog as ExternalMeshLog

/**
 * Represents a log entry in the database.
 *
 * Logs are used for auditing radio traffic, telemetry history, and debugging.
 *
 * @property uuid Unique identifier for this log entry.
 * @property message_type The type of message (e.g., "Packet", "Telemetry", "LogRecord").
 * @property received_date Timestamp when the log was recorded.
 * @property raw_message A string representation of the raw data.
 * @property fromNum The node number that sent the packet.
 * @property portNum The application port number associated with the data.
 * @property fromRadio The decoded [FromRadio] protobuf object.
 */
@Suppress("EmptyCatchBlock", "SwallowedException", "ConstructorParameterNaming")
@Entity(
    tableName = "log",
    indices =
    [
        Index(value = ["from_num"]),
        Index(value = ["port_num"]),
        Index(value = ["received_date"]),
        Index(value = ["from_num", "port_num", "received_date"]),
        Index(value = ["type", "received_date"]),
    ],
)
data class MeshLog(
    @PrimaryKey val uuid: String,
    @ColumnInfo(name = "type") val message_type: String,
    @ColumnInfo(name = "received_date") val received_date: Long,
    @ColumnInfo(name = "message") val raw_message: String,
    @ColumnInfo(name = "from_num", defaultValue = "0") val fromNum: Int = 0,
    @ColumnInfo(name = "port_num", defaultValue = "0") val portNum: Int = 0,
    @ColumnInfo(name = "from_radio", typeAffinity = ColumnInfo.BLOB, defaultValue = "x''")
    val fromRadio: FromRadio = FromRadio.Builder().build(),
    @ColumnInfo(name = "frequency_error") val frequencyError: Float? = null,
    @ColumnInfo(name = "coding_rate") val codingRate: Int? = null,
    @ColumnInfo(name = "sf_tier") val sfTier: Int? = null,
    @ColumnInfo(name = "rssi") val rssi: Int? = null,
    @ColumnInfo(name = "snr") val snr: Float? = null,
    @ColumnInfo(name = "jencore_flags") val jenCoreFlags: Int? = null,
    @ColumnInfo(name = "jencore_relay_node") val jenCoreRelayNode: Int? = null,
    /** Hex of the JenCore path tail (tag 67); kept as text so the debug panel can show it without a converter. */
    @ColumnInfo(name = "jencore_path") val jenCorePath: String? = null,
    /** Packet channel index when decrypted, or the channel hash (0-255) when encrypted. */
    @ColumnInfo(name = "channel", defaultValue = "0") val channel: Int = 0,
    /** True when the app received this packet without being able to decrypt it. */
    @ColumnInfo(name = "encrypted", defaultValue = "0") val encrypted: Boolean = false,
    /**
     * Last byte of the node number that last transmitted this packet (`MeshPacket.relay_node`), or null when the packet
     * carried none. Kept as a column so relay statistics can be aggregated in SQL instead of decoding every blob.
     */
    @ColumnInfo(name = "relay_node") val relayNode: Int? = null,
    /** Hops the packet travelled (`hop_start - hop_limit`), or null when the sender did not report it. */
    @ColumnInfo(name = "hops_away") val hopsAway: Int? = null,
) {

    @Ignore
    val meshPacket: MeshPacket?
        get() = fromRadio.packet

    @Ignore
    val nodeInfo: NodeInfo?
        get() = fromRadio.node_info

    @Ignore
    val myNodeInfo: MyNodeInfo?
        get() = fromRadio.my_info

    @Ignore
    val position: Position?
        get() =
            fromRadio.packet?.decoded?.payload?.let {
                if (fromRadio.packet?.decoded?.portnum == org.meshtastic.proto.PortNum.POSITION_APP) {
                    Position.ADAPTER.decodeOrNull(it, Logger)
                } else {
                    null
                }
            } ?: nodeInfo?.position

    companion object {
        /**
         * The node number used to represent the local node in the logs.
         *
         * Using 0 instead of the actual node number ensures log continuity even if the radio hardware or local ID
         * changes.
         */
        const val NODE_NUM_LOCAL = 0
    }
}

/** A [MeshLog] with its rowid, the cursor that continues a receive-order page read. */
data class MeshLogRow(@ColumnInfo(name = "log_rowid") val rowId: Long, @Embedded val log: MeshLog)

fun MeshLog.asExternalModel() = ExternalMeshLog(
    uuid = uuid,
    message_type = message_type,
    received_date = received_date,
    raw_message = raw_message,
    fromNum = fromNum,
    portNum = portNum,
    fromRadio = fromRadio,
    frequencyError = frequencyError,
    codingRate = codingRate,
    sfTier = sfTier,
    rssi = rssi,
    snr = snr,
    jenCoreFlags = jenCoreFlags,
    jenCoreRelayNode = jenCoreRelayNode,
    jenCorePath = jenCorePath,
    channel = channel,
    encrypted = encrypted,
)

/** `relay_node` is a single byte; 0 means the transmitter did not set it. */
internal fun MeshPacket.relayNodeOrNull(): Int? = relay_node.takeIf { it != 0 }

/**
 * Hops travelled, or null when that cannot be known: MQTT packets never crossed the radio, firmware that predates
 * `hop_start` leaves it 0 with no bitfield, and a limit above the start is not a real reading.
 */
internal fun MeshPacket.hopsAwayOrNull(): Int? = when {
    via_mqtt == true -> null
    hop_start == 0 && (decoded?.bitfield ?: 0) == 0 -> null
    hop_limit > hop_start -> null
    else -> hop_start - hop_limit
}

fun ExternalMeshLog.asEntity() = MeshLog(
    uuid = uuid,
    message_type = message_type,
    received_date = received_date,
    raw_message = raw_message,
    fromNum = fromNum,
    portNum = portNum,
    fromRadio = fromRadio,
    frequencyError = frequencyError,
    codingRate = codingRate,
    sfTier = sfTier,
    rssi = rssi,
    snr = snr,
    jenCoreFlags = jenCoreFlags,
    jenCoreRelayNode = jenCoreRelayNode,
    jenCorePath = jenCorePath,
    channel = channel,
    encrypted = encrypted,
    relayNode = fromRadio.packet?.relayNodeOrNull(),
    hopsAway = fromRadio.packet?.hopsAwayOrNull(),
)
