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
package org.meshtastic.core.model

import co.touchlab.kermit.Logger
import org.meshtastic.core.model.util.decodeOrNull
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MyNodeInfo
import org.meshtastic.proto.NodeInfo
import org.meshtastic.proto.Position

/**
 * Represents a log entry in shared repository/domain code.
 *
 * Logs are used for auditing radio traffic, telemetry history, and debugging.
 */
@Suppress("EmptyCatchBlock", "SwallowedException", "ConstructorParameterNaming")
data class MeshLog(
    val uuid: String,
    val message_type: String,
    val received_date: Long,
    val raw_message: String,
    val fromNum: Int = 0,
    val portNum: Int = 0,
    val fromRadio: FromRadio = FromRadio.Builder().build(),
    /** Nexus receiver diagnostics for a received packet; null on firmware that does not send them. */
    val frequencyError: Float? = null,
    val codingRate: Int? = null,
    /**
     * Raw Nexus `rx_sf_tier` (tag 68): spreading factor and TIER detector, see [org.meshtastic.core.model.RxSfTier].
     */
    val sfTier: Int? = null,
    /** Receiver metrics captured when the log was written, so they survive independently of the protobuf blob. */
    val rssi: Int? = null,
    val snr: Float? = null,
    /** Nexus/JenCore packed flags (tag 65), or null for an ordinary Meshtastic packet. */
    val jenCoreFlags: Int? = null,
    /** Resolved low 16 bits of the last JenCore repeater (tag 66), or null when unresolved/absent. */
    val jenCoreRelayNode: Int? = null,
    /** Hex of the JenCore path tail (tag 67). */
    val jenCorePath: String? = null,
    /** Packet channel index when decrypted, or the channel hash (0-255) when encrypted. */
    val channel: Int = 0,
    /** True when the app could not decrypt this packet. */
    val encrypted: Boolean = false,
) {
    val meshPacket = fromRadio.packet

    val nodeInfo: NodeInfo?
        get() = fromRadio.node_info

    val myNodeInfo: MyNodeInfo?
        get() = fromRadio.my_info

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

        /** [message_type] of the log that holds the radio's `MyNodeInfo`, written once per config download. */
        const val TYPE_MY_INFO = "MyInfo"
    }
}
