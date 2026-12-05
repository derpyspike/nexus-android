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
package org.meshtastic.core.repository

import kotlinx.coroutines.Job
import org.meshtastic.proto.MeshPacket

/** Interface for handling traceroute responses from the mesh. */
interface TracerouteHandler {
    /** Records the start time for a traceroute request sent to [destination]. */
    fun recordStartTime(requestId: Int, destination: Int)

    /**
     * Processes a traceroute packet.
     *
     * @param packet The received mesh packet.
     * @param logUuid Optional UUID for the associated log entry.
     * @param logInsertJob Optional job for the log entry insertion, to ensure ordering.
     * @param session The immutable transport session that admitted [packet].
     * @param rssi The response packet's received signal strength, when reported.
     * @param snr The response packet's signal-to-noise ratio, when reported.
     * @param frequencyError The Nexus receiver frequency offset, when reported.
     * @param codingRate The Nexus LoRa coding rate, when reported.
     */
    fun handleTraceroute(
        packet: MeshPacket,
        logUuid: String?,
        logInsertJob: Job?,
        session: RadioSessionContext,
        rssi: Int? = null,
        snr: Float? = null,
        frequencyError: Float? = null,
        codingRate: Int? = null,
        sfTier: Int? = null,
    )
}
