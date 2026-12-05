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
package org.meshtastic.feature.connections.model

import org.meshtastic.core.common.util.normalizeAddress
import org.meshtastic.core.model.Node
import org.meshtastic.proto.User

/** A radio's own node as last seen while connected: enough for its badge and long name. */
data class RememberedRadio(val address: String, val num: Int, val shortName: String, val longName: String) {
    fun toNode(): Node {
        val id = "!" + num.toUInt().toString(HEX).padStart(ID_DIGITS, '0')
        return Node(num = num, user = User.Builder().id(id).long_name(longName).short_name(shortName).build())
    }

    private companion object {
        const val HEX = 16
        const val ID_DIGITS = 8
    }
}

/**
 * Keeps each radio's badge for the device list. Every radio has its own node database and the list looks nodes up in
 * the active one, so once the app switches away (on disconnect, to the empty default database) the other radios lose
 * their badge. This remembers each radio's own node by address and fills it in when the live lookup has none.
 */
object RememberedRadios {
    private const val ADDRESS = 0
    private const val NUM = 1
    private const val SHORT_NAME = 2
    private const val LONG_NAME = 3
    private const val FIELDS = 4
    private const val MAX_RADIOS = 64

    fun decode(text: String): Map<String, RememberedRadio> = text
        .lineSequence()
        .mapNotNull { line ->
            val parts = line.split('\t')
            val num = parts.getOrNull(NUM)?.toIntOrNull()
            if (parts.size != FIELDS || num == null || parts[ADDRESS].isBlank()) {
                null
            } else {
                RememberedRadio(parts[ADDRESS], num, parts[SHORT_NAME], parts[LONG_NAME])
            }
        }
        .associateBy { it.address }

    fun encode(radios: Collection<RememberedRadio>): String = radios.joinToString("\n") {
        listOf(it.address, it.num.toString(), clean(it.shortName), clean(it.longName)).joinToString("\t")
    }

    /** [known] updated with every entry the live lookup labelled; the newest radios win once over the cap. */
    fun learn(known: Map<String, RememberedRadio>, entries: List<DeviceListEntry>): Map<String, RememberedRadio> {
        val seen =
            entries.filter(::namesRadio).mapNotNull { entry ->
                val node = entry.node ?: return@mapNotNull null
                RememberedRadio(key(entry), node.num, node.user.short_name, node.user.long_name)
            }
        if (seen.all { known[it.address] == it }) return known
        val fresh = seen.associateBy { it.address }
        return (known - fresh.keys + fresh).entries.toList().takeLast(MAX_RADIOS).associate { it.key to it.value }
    }

    fun key(entry: DeviceListEntry): String = normalizeAddress(entry.fullAddress)

    /** A serial port or USB model id is not one radio, so it never borrows a remembered badge. */
    fun namesRadio(entry: DeviceListEntry): Boolean = entry !is DeviceListEntry.Usb || entry.addressNamesRadio

    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ')
}

/** Gives every entry without a live node the badge its radio had when last connected. */
fun List<DeviceListEntry>.withRememberedRadios(remembered: Map<String, RememberedRadio>): List<DeviceListEntry> =
    map { entry ->
        val radio = remembered[RememberedRadios.key(entry)]
        if (entry.node != null || radio == null || !RememberedRadios.namesRadio(entry)) {
            entry
        } else {
            entry.copy(node = radio.toNode())
        }
    }

fun DiscoveredDevices.withRememberedRadios(remembered: Map<String, RememberedRadio>) = copy(
    bleDevices = bleDevices.withRememberedRadios(remembered),
    usbDevices = usbDevices.withRememberedRadios(remembered),
    discoveredTcpDevices = discoveredTcpDevices.withRememberedRadios(remembered),
    recentTcpDevices = recentTcpDevices.withRememberedRadios(remembered),
    virtualDevices = virtualDevices.withRememberedRadios(remembered),
)

fun DiscoveredDevices.all(): List<DeviceListEntry> =
    bleDevices + usbDevices + discoveredTcpDevices + recentTcpDevices + virtualDevices
