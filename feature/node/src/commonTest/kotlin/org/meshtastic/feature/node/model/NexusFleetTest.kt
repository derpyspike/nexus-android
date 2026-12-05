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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NexusFleetTest {
    private fun reply(sender: Int, time: Long, text: String) = NexusReply(time, time, sender, "N$sender", text)

    private fun exchange(
        uuid: Long,
        command: String,
        sentAt: Long,
        vararg replies: NexusReply,
        target: NexusTarget = NexusTarget.Broadcast,
    ) = NexusExchange(uuid, command, target, sentAt, replies.toList())

    @Test
    fun `version uptime and heap are read only from lines of the exact shape`() {
        assertEquals("2.7.9.abc123", parseVersion(listOf("JT VERSION: 2.7.9.abc123")))
        assertNull(parseVersion(listOf("Ver: 2.7.9")))
        assertEquals(2 * 86_400L + 3 * 3_600L + 4 * 60L + 5, parseUptime(listOf("JT UPTIME: 2d 3h 4m 5s")))
        assertNull(parseUptime(listOf("JT UPTIME: 2d 3h 4m")))
        assertEquals(41, parseHeapPercent(listOf("JT HEAP:", "U:1000(41%) F:1400", "MaxBlk:900")))
        assertNull(parseHeapPercent(listOf("U:1000(141%) F:1400")))
    }

    @Test
    fun `queries match every spelling but not a command that changes something`() {
        assertTrue(NexusQuery.VERSION.matches("v"))
        assertTrue(NexusQuery.GROUPS.matches("group  list"))
        assertTrue(!NexusQuery.GROUPS.matches("GROUP ADD roof"))
        assertTrue(NexusQuery.ZERO_HOP.matches("ZH HEX"))
        assertTrue(!NexusQuery.ZERO_HOP.matches("ZH SHORT ROUTER"))
        assertTrue(!NexusQuery.CHANNEL_ALLOW.matches("PRALLOW ADD 12"))
    }

    @Test
    fun `older numbers are older and an unreadable version is only different`() {
        val standings = versionStandings(listOf("2.7.9.aaa", "2.7.9.aaa", "2.7.9.bbb", "2.6.11.ccc", "custom"))
        assertEquals(NexusVersionStanding.NEWEST, standings["2.7.9.aaa"])
        assertEquals(NexusVersionStanding.DIFFERENT, standings["2.7.9.bbb"])
        assertEquals(NexusVersionStanding.OLDER, standings["2.6.11.ccc"])
        assertEquals(NexusVersionStanding.DIFFERENT, standings["custom"])
    }

    @Test
    fun `version numbers compare as numbers not as text`() {
        val standings = versionStandings(listOf("2.7.10.a", "2.7.9.b"))
        assertEquals(NexusVersionStanding.NEWEST, standings["2.7.10.a"])
        assertEquals(NexusVersionStanding.OLDER, standings["2.7.9.b"])
    }

    @Test
    fun `fleet rows join each node's newest answers whatever the request was aimed at`() {
        val exchanges =
            listOf(
                exchange(4, "HEAP", 4000, reply(7, 4100, "JT HEAP:\nU:10(80%) F:2\nMaxBlk:1\nFrag:3% (Contig)")),
                exchange(3, "UP", 3000, reply(7, 3100, "🟢 JT UPTIME: 0d 1h 0m 0s"), target = NexusTarget.Device(7)),
                exchange(
                    2,
                    "VERSION",
                    2000,
                    reply(7, 2100, "JT VERSION: 2.7.9.a"),
                    reply(8, 2200, "JT VERSION: 2.7.8.b"),
                ),
                exchange(1, "VERSION", 1000, reply(7, 1100, "JT VERSION: 2.7.0.old")),
            )
        val rows = nexusFleetRows(exchanges)
        // Older firmware sorts first.
        assertEquals(listOf(8, 7), rows.map { it.nodeNum })
        val seven = rows.first { it.nodeNum == 7 }
        assertEquals("2.7.9.a", seven.version)
        assertEquals(NexusVersionStanding.NEWEST, seven.standing)
        assertEquals(3_600L, seven.uptimeSeconds)
        assertEquals(80, seven.heapPercent)
        assertNull(seven.dropShare)
        assertEquals(NexusVersionStanding.OLDER, rows.first().standing)
        assertNull(rows.first().heapPercent)
    }

    @Test
    fun `drop share comes from the firewall totals`() {
        val stats = "P1: JT Firewall Stats:\nProcessed: 400\nBypass: 3 (0.8%)  NXS:1 FAV:2\nDrop: 100 (25.0%)\n"
        val rows = nexusFleetRows(listOf(exchange(1, "FWS", 1000, reply(7, 1100, stats))))
        val row = rows.single()
        assertEquals(400L, row.processed)
        assertEquals(100L, row.dropped)
        assertEquals(0.25f, assertNotNull(row.dropShare))
    }

    @Test
    fun `a roll call lists who answered with the delay and who went silent`() {
        val exchanges =
            listOf(
                exchange(3, "VERSION", 9000, reply(8, 12_500, "JT VERSION: x"), reply(7, 10_000, "JT VERSION: x")),
                // Aimed elsewhere: not part of this target's roll calls.
                exchange(2, "VERSION", 5000, reply(5, 5100, "JT VERSION: x"), target = NexusTarget.Group("roof")),
                exchange(1, "V", 1000, reply(9, 1100, "JT VERSION: x"), reply(7, 1200, "JT VERSION: x")),
            )
        val call = assertNotNull(nexusRollCall(exchanges, NexusTarget.Broadcast))
        assertEquals(listOf(7 to 1000L, 8 to 3500L), call.answered.map { it.nodeNum to it.delayMs })
        assertEquals(listOf(9), call.silent.map { it.nodeNum })
        assertEquals(1, call.earlierCalls)
        assertNull(nexusRollCall(exchanges, NexusTarget.Local))
    }

    @Test
    fun `channel lists need the right list name and figures that agree`() {
        assertEquals(listOf(12, 300), parseChannelList(listOf("JT Whitelist: 12(0xC) 300(0x12C)"), allow = true))
        assertEquals(emptyList(), parseChannelList(listOf("JT Blacklist:"), allow = false))
        assertNull(parseChannelList(listOf("JT Whitelist: 12(0xC)"), allow = false))
        // Decimal and hex disagree: a damaged line, not a list.
        assertNull(parseChannelList(listOf("JT Whitelist: 12(0xD)"), allow = true))
        assertNull(parseChannelList(listOf("JT Whitelist: 12(0xC) 30"), allow = true))
    }

    @Test
    fun `channel list commands refuse hashes the firmware refuses`() {
        assertEquals("PRALLOW ADD 12", channelListCommand(allow = true, add = true, hash = 12))
        assertEquals("PRBLOCK REM 255", channelListCommand(allow = false, add = false, hash = 255))
        assertNull(channelListCommand(allow = true, add = true, hash = 7))
        assertNull(channelListCommand(allow = true, add = true, hash = 256))
        assertEquals(26, parseChannelHash("0x1A"))
        assertEquals(26, parseChannelHash(" 26 "))
        assertNull(parseChannelHash("3"))
        assertNull(parseChannelHash("abc"))
    }

    @Test
    fun `the zero-hop list is complete only when the count and the bytes agree`() {
        val list = assertNotNull(parseZeroHopList(listOf("JT ZH [manual] (3): 0A 1F FE")))
        assertEquals(listOf(0x0A, 0x1F, 0xFE), list.relays)
        assertTrue(list.complete)
        val cut = assertNotNull(parseZeroHopList(listOf("JT ZH [manual] (9): 0A 1F FE")))
        assertTrue(!cut.complete)
        val empty = assertNotNull(parseZeroHopList(listOf("JT: ZH [manual] (short) empty")))
        assertTrue(empty.relays.isEmpty() && empty.complete)
        // A byte cut in half at the end is not the shape.
        assertNull(parseZeroHopList(listOf("JT ZH [manual] (3): 0A 1F F")))
    }

    @Test
    fun `zero-hop commands are two hex digits`() {
        assertEquals("ZH ADD 0A", zeroHopCommand(add = true, relay = 10))
        assertEquals("ZH DEL FE", zeroHopCommand(add = false, relay = 0xFE))
        assertNull(zeroHopCommand(add = true, relay = 256))
        assertEquals(0x3F, parseRelayByte("0x3f"))
        assertEquals(5, parseRelayByte("5"))
        assertNull(parseRelayByte("123"))
        assertNull(parseRelayByte("zz"))
    }

    @Test
    fun `groups are read slot by slot and empty slots dropped`() {
        assertEquals(listOf("roof", "lab"), parseGroups(listOf("JT Groups: [roof] [] [lab] []")))
        assertEquals(emptyList(), parseGroups(listOf("JT Groups: [] [] [] []")))
        assertNull(parseGroups(listOf("JT Groups: [roof] [] [lab]")))
        assertEquals("GROUP ADD roof", groupCommand(add = true, name = " roof "))
        assertNull(groupCommand(add = true, name = "much too long"))
    }

    @Test
    fun `group members come from each node's newest answer`() {
        val exchanges =
            listOf(
                exchange(2, "GROUP LIST", 2000, reply(7, 2100, "JT Groups: [roof] [] [] []")),
                exchange(
                    1,
                    "GROUP",
                    1000,
                    reply(7, 1100, "JT Groups: [old] [] [] []"),
                    reply(8, 1200, "JT Groups: [Roof] [lab] [] []"),
                ),
            )
        val members = nexusGroupMembers(nexusQueryAnswers(exchanges, NexusQuery.GROUPS))
        assertEquals(listOf("lab", "roof"), members.map { it.group.lowercase() })
        assertEquals(listOf("N7", "N8"), members.first { it.group.lowercase() == "roof" }.members)
    }
}
