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
package org.meshtastic.feature.node.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reply texts as OxiMesh `crates/oximesh-nexus/src/commands/radio/adsb.rs` writes them. */
class AdsbNodeStatusTest {
    private fun exchange(command: String, target: NexusTarget, vararg replies: Pair<Long, String>) = NexusExchange(
        uuid = 1,
        command = command,
        target = target,
        sentAt = 0,
        replies = replies.mapIndexed { i, (time, text) -> NexusReply(i.toLong(), time, 1, "node", text) },
    )

    @Test
    fun `the status line is read`() {
        assertEquals(
            AdsbNodeStatus(on = true, frames = 1234, bad = 5, jraw = true, supported = true),
            parseAdsbStatus("OM ADS-B: ON 1090MHz frames:1234 bad:5 JRAW:on | caps:ADSB"),
        )
        assertEquals(
            AdsbNodeStatus(on = false, frames = 0, bad = 0, jraw = false, supported = false),
            parseAdsbStatus("OM ADS-B: OFF 1090MHz frames:0 bad:0 JRAW:off | caps:none"),
        )
    }

    @Test
    fun `other answers carry no status`() {
        assertNull(parseAdsbStatus("OM: ADS-B on in 5s: 1090 MHz receive only, no mesh until SETADSB OFF."))
        assertNull(parseAdsbStatus("OM: SETADSB not supported on this radio"))
    }

    @Test
    fun `the newest local SETADSB reply wins and RAW off is seen in both forms`() {
        val exchanges =
            listOf(
                exchange(
                    "SETADSB",
                    NexusTarget.Local,
                    10L to "OM ADS-B: OFF 1090MHz frames:0 bad:0 JRAW:off | caps:ADSB",
                ),
                exchange(
                    "SETADSB ON",
                    NexusTarget.Local,
                    20L to
                        "OM: ADS-B on in 5s: 1090 MHz receive only, no mesh until SETADSB OFF. " +
                        "JRAW (RAW_TUNNEL_TO_PHONE) is off: frames won't reach the phone.",
                ),
                exchange("FEATURES", NexusTarget.Local, 30L to "JT FEATURES: 0x10"),
                exchange(
                    "SETADSB",
                    NexusTarget.Device(7),
                    40L to "OM ADS-B: ON 1090MHz frames:1 bad:0 JRAW:on | caps:ADSB",
                ),
            )

        val reply = latestAdsbReply(exchanges)

        assertEquals(20L, reply?.time)
        assertNull(reply?.status)
        assertTrue(reply!!.rawTunnelOff())
        assertTrue(latestAdsbReply(exchanges.take(1))!!.rawTunnelOff())
        assertFalse(
            latestAdsbReply(
                listOf(
                    exchange(
                        "SETADSB",
                        NexusTarget.Local,
                        1L to "OM ADS-B: ON 1090MHz frames:3 bad:0 JRAW:on | caps:ADSB",
                    ),
                ),
            )!!
                .rawTunnelOff(),
        )
    }
}
