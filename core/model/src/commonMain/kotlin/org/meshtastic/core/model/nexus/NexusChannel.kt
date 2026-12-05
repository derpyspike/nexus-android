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
package org.meshtastic.core.model.nexus

import org.meshtastic.proto.ChannelSettings

private const val NEXUS_CHANNEL_JENNY = "Jenny"
private const val NEXUS_CHANNEL_NEXUS = "Nexus"

/**
 * The index of the channel Nexus commands go out on, or -1 when the radio has no such channel.
 *
 * With a [preferredName] it is the first channel of that name and nothing else: a command must never land on a channel
 * the user did not choose, so a missing preferred channel is reported instead of replaced. Without one it is the first
 * channel named "Jenny", else the first named "Nexus".
 */
fun nexusChannelIndex(settings: List<ChannelSettings>, preferredName: String = ""): Int {
    fun indexOf(name: String) = settings.indexOfFirst { it.name.trim().equals(name, ignoreCase = true) }
    val preferred = preferredName.trim()
    return if (preferred.isNotEmpty()) {
        indexOf(preferred)
    } else {
        indexOf(NEXUS_CHANNEL_JENNY).takeIf { it >= 0 } ?: indexOf(NEXUS_CHANNEL_NEXUS)
    }
}
