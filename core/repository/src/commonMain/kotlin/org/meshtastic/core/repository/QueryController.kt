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

import org.meshtastic.core.model.Position

/**
 * Mesh query operations — position, traceroute, telemetry, user info, and metadata.
 *
 * These are "pull" operations that request data from remote nodes. When the SDK is adopted, implementations delegate to
 * `RadioClient.telemetry` and `RadioClient.routing` sub-APIs.
 *
 * @see RadioController which extends this interface for backward compatibility
 */
interface QueryController {

    /** Requests device metadata from a remote node. A [requestId] of 0 lets the sender assign one. */
    suspend fun refreshMetadata(destNum: Int, requestId: Int = 0)

    /**
     * Requests the current GPS position from a remote node. A [requestId] of 0 lets the sender assign one; [channel]
     * sends it on that channel index when given.
     */
    suspend fun requestPosition(destNum: Int, currentPosition: Position, requestId: Int = 0, channel: Int? = null)

    /** Requests detailed user info from a remote node. A [requestId] of 0 lets the sender assign one. */
    suspend fun requestUserInfo(destNum: Int, requestId: Int = 0)

    /** Initiates a traceroute request to a remote node, on [channel] when given. */
    suspend fun requestTraceroute(requestId: Int, destNum: Int, channel: Int? = null)

    /** Broadcasts a zero-hop traceroute so only directly heard nodes answer. */
    suspend fun requestZeroHopTraceroute(requestId: Int)

    /** Requests telemetry data from a remote node. */
    suspend fun requestTelemetry(requestId: Int, destNum: Int, typeValue: Int)

    /** Requests neighbor information (detected nodes) from a remote node. */
    suspend fun requestNeighborInfo(requestId: Int, destNum: Int)
}
