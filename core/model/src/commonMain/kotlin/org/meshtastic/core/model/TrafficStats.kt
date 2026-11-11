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
package org.meshtastic.core.model

/** One node's packet count on one channel. */
data class ChannelTraffic(val channel: Int, val encrypted: Boolean, val nodeNum: Int, val count: Int)

/** Packets received from one node on one port. */
data class PortTraffic(val portNum: Int, val count: Int)

/** One node's packet count on one port, used by the all-nodes port traffic screen. */
data class PortTrafficByNode(val portNum: Int, val nodeNum: Int, val count: Int)
