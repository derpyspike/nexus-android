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

import kotlinx.serialization.Serializable

/**
 * One ACK received for an outgoing packet.
 *
 * The values describe the ACK's return path into this radio, not the original transmission: [relayNode] is the last
 * relay that forwarded the ACK (low byte), and the signal fields are how this radio heard that ACK copy.
 */
@Serializable
data class AckInfo(
    val relayNode: Int? = null,
    val rssi: Int? = null,
    val snr: Float? = null,
    val frequencyError: Float? = null,
    val codingRate: Int? = null,
    /**
     * Raw Nexus `rx_sf_tier` (tag 68): spreading factor and TIER detector, see [org.meshtastic.core.model.RxSfTier].
     */
    val sfTier: Int? = null,
    /** Hops the ACK travelled on the return path; -1 when the radio did not report the hop counters. */
    val hopsUsed: Int = -1,
)
