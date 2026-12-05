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

/**
 * Receiver-side diagnostics that Nexus firmware adds to `MeshPacket` outside the upstream protobuf schema.
 *
 * Both fields are optional: upstream firmware, and Nexus builds that did not measure a value, simply omit the wire
 * fields, in which case the parser returns nulls and the UI shows nothing.
 */
data class PacketDiagnostics(
    /** Frequency error estimate in Hz, or null when the packet did not carry one. */
    val frequencyError: Float? = null,
    /** Raw LoRa header coding rate (1-7); the displayed denominator is this value + 4. Null when absent. */
    val codingRate: Int? = null,
    /** Nexus/JenCore packed flags (tag 65), or null when this is not a JenCore frame. */
    val jenCoreFlags: Int? = null,
    /** Resolved node number of the last JenCore repeater (tag 66), or null when unresolved/absent. */
    val jenCoreRelayNode: Int? = null,
    /** Tail of the JenCore path (tag 67), whole public-key prefixes, or null when absent. */
    val jenCorePath: ByteString? = null,
    /** Raw `rx_sf_tier` byte (tag 68): spreading factor and TIER detector, see [RxSfTier]. Null when absent. */
    val sfTier: Int? = null,
)
