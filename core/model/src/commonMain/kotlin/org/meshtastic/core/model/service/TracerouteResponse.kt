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
package org.meshtastic.core.model.service

data class TracerouteResponse(
    val message: String,
    val destinationNodeNum: Int,
    val requestId: Int,
    val forwardRoute: List<Int> = emptyList(),
    val returnRoute: List<Int> = emptyList(),
    val logUuid: String? = null,
    val rssi: Int? = null,
    val snr: Float? = null,
    val frequencyError: Float? = null,
    val codingRate: Int? = null,
    /**
     * Raw Nexus `rx_sf_tier` (tag 68): spreading factor and TIER detector, see [org.meshtastic.core.model.RxSfTier].
     */
    val sfTier: Int? = null,
    /** Local channel index the response arrived on, or null when it is not known. */
    val channel: Int? = null,
    /** Name of [channel] in the radio's channel set, or null when that slot is not configured. */
    val channelName: String? = null,
) {
    val hasOverlay: Boolean
        get() = forwardRoute.isNotEmpty() || returnRoute.isNotEmpty()
}
