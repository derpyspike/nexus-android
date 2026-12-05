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
package org.meshtastic.feature.node.jencore.discover

import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.MeshCoreDiscovered
import kotlin.test.Test
import kotlin.test.assertEquals

class RepeaterDiscoveryTest {
    private val keyA = "aa".repeat(32).decodeHex()
    private val keyB = "bb".repeat(32).decodeHex()

    @Test
    fun `answers with our tag are listed once per repeater`() {
        val start = RepeaterDiscovery(tag = 7, sentAt = 0, state = DiscoverState.LISTENING)

        val after =
            start
                .heard(MeshCoreDiscovered(7, 2, -3f, keyA), rssi = -90, snr = 4f, at = 1)
                .heard(MeshCoreDiscovered(7, 2, -1f, keyA), rssi = -80, snr = 6f, at = 2)
                .heard(MeshCoreDiscovered(8, 2, 0f, keyB), rssi = -70, snr = 8f, at = 3)
                .heard(MeshCoreDiscovered(7, 2, 2f, keyB), rssi = null, snr = null, at = 4)

        assertEquals(listOf(keyA, keyB), after.found.map { it.publicKey })
        assertEquals(-3f, after.found.first().snrThere)
        assertEquals(DiscoverState.DONE, after.finished().state)
    }

    @Test
    fun `a request the radio refused hears nothing and stays refused`() {
        val refused = RepeaterDiscovery(tag = 7, sentAt = 0, state = DiscoverState.NOT_SENT)

        val after = refused.heard(MeshCoreDiscovered(7, 2, 0f, keyA), rssi = null, snr = null, at = 1).finished()

        assertEquals(refused, after)
    }
}
