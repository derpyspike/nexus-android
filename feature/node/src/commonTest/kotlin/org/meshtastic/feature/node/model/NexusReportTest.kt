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

class NexusReportTest {

    private fun answer(vararg texts: String, missing: List<Int> = emptyList()): NexusAssembledAnswer {
        val replies = texts.mapIndexed { index, text -> NexusReply(index.toLong(), 1000L + index, 7, "N7", text) }
        return NexusAnswer(7, "N7", replies, missing).assembled()
    }

    @Test
    fun `pages are joined in number order and lines cut by a page boundary are whole again`() {
        val assembled =
            answer(
                "🔴 JT: Paging firewall stats...",
                "P2: op: 12 (3.0%)\nAccept: 5 (1.0%)\n",
                "P1: JT Firewall Stats:\nProcessed: 400\nDr",
            )
        assertTrue("Drop: 12 (3.0%)" in assembled.lines)
        assertTrue("Processed: 400" in assembled.lines)
        assertTrue("JT: Paging firewall stats..." in assembled.lines)
        assertEquals(
            listOf("JT Firewall Stats:", "Processed: 400", "Drop: 12 (3.0%)", "Accept: 5 (1.0%)"),
            assembled.pagedLines,
        )
    }

    @Test
    fun `text after the last newline is never trusted`() {
        // The count may be the start of a longer number whose rest was on a page that never came.
        val assembled = answer("P1: JT Firewall Stats:\nProcessed: 400\nSig Drop: 1")
        assertEquals(listOf("JT Firewall Stats:", "Processed: 400"), assembled.pagedLines)
    }

    @Test
    fun `lines touching a missing page are left out and the gap is kept in the text`() {
        val assembled = answer("P1: A: 1\nB: 2", "P3: 9\nD: 4\nE: 5\n", missing = listOf(2))
        assertEquals(listOf("A: 1", "D: 4", "E: 5"), assembled.pagedLines)
        assertEquals(listOf(2), assembled.parts.filterIsInstance<NexusTextPart.Gap>().single().pages)
    }

    @Test
    fun `a missing first page is a gap too`() {
        val assembled = answer("P2: tail\nB: 2\n", missing = listOf(1))
        assertEquals(listOf("B: 2"), assembled.pagedLines)
        assertTrue(assembled.parts.first() is NexusTextPart.Gap)
    }

    @Test
    fun `report kinds match their command in every accepted spelling`() {
        assertTrue(NexusReportKind.FIREWALL_STATS.matches("fws"))
        assertTrue(NexusReportKind.RL_BUCKETS.matches("RL   buckets"))
        assertTrue(NexusReportKind.CRON.matches("CRON"))
        assertTrue(!NexusReportKind.CRON.matches("CRON ADD PER 60 INFO"))
        assertTrue(!NexusReportKind.MACROS.matches("MACRO SET a INFO"))
    }

    @Test
    fun `firewall counters are read from the exact lines the firmware prints`() {
        val lines =
            listOf(
                "Processed: 1000",
                "Bypass: 10 (1.0%)  NXS:7 FAV:3",
                "Drop:   250 (25.0%)",
                "PKI: 4 (L:1 R:3)  PRIV: 9  WL: 0  BL: 2",
                "HOP: 6:11 7:12  PRE: 13  ACKS: 14",
                "Port: AD:1 TX:22 KV:3 AL:4 WP:5",
                "Trace Dir:6 (L:2 R:4)",
                "OUT Drop: NI:1 PO:2 TL:3 TR:4 AD:5 RO:6",
                "RL Drop: TX:31 TR:32 OT:33",
            )
        val counters = parseFirewallStats(lines)
        assertEquals(1000L, counters.first { it.label == "Processed" }.value)
        assertEquals(250L, counters.first { it.label == "Dropped" }.value)
        val inbound = firewallDropCounts(counters, NexusMaskKind.DROPS)
        assertEquals(22L, inbound["TEXT"])
        assertEquals(1L, inbound["PKI_LOCAL"])
        assertEquals(12L, inbound["HOP7"])
        assertEquals(4L, inbound["TRACEROUTE_DIRECT_REMOTE"])
        assertEquals(31L, inbound["RL_TEXT"])
        assertEquals(1L, inbound["ADMIN"])
        val outbound = firewallDropCounts(counters, NexusMaskKind.OUT_DROPS)
        assertEquals(5L, outbound["ADMIN"])
        assertEquals(6L, outbound["ROUTING"])
        assertTrue(firewallDropCounts(counters, NexusMaskKind.FEATURES).isEmpty())
    }

    @Test
    fun `every firewall switch name used by the counters exists in the mask tables`() {
        val all =
            parseFirewallStats(
                listOf(
                    "PKI: 0 (L:0 R:0)  PRIV: 0  WL: 0  BL: 0",
                    "HOP: 6:0 7:0  PRE: 0  ACKS: 0",
                    "Req: NI:0 PO:0 TL:0",
                    "BReq: NI:0 PO:0 TL:0",
                    "Port: NI:0 PO:0 TL:0",
                    "Port: NB:0 TR:0 SF:0",
                    "Port: AD:0 TX:0 KV:0 AL:0 WP:0",
                    "TL Sub: Dev:0 Pwr:0 Env:0 Oth:0",
                    "POS Src: Man:0 GPS:0 Oth:0  NoMQTT: 0",
                    "Trace Loc:0 Rem:0",
                    "Trace Dir:0 (L:0 R:0)",
                    "OUT Drop: NI:0 PO:0 TL:0 TR:0 AD:0 RO:0",
                    "RL Drop: TX:0 TR:0 OT:0",
                    "RL Drop: NI:0 PO:0 TL:0 PR:0",
                ),
            )
        val inboundNames = NexusMaskKind.DROPS.bits.map { it.name }.toSet()
        val outboundNames = NexusMaskKind.OUT_DROPS.bits.map { it.name }.toSet()
        all.filter { it.bit != null }
            .forEach { counter ->
                assertTrue(
                    counter.bit in if (counter.outbound) outboundNames else inboundNames,
                    "unknown switch ${counter.bit}",
                )
            }
        assertEquals(51, all.count { it.bit != null })
    }

    @Test
    fun `lines of another shape are ignored rather than half read`() {
        assertTrue(
            parseFirewallStats(listOf("Sig Drop: 5Fwd Phone: Opaque:1 ForeignPKI:2", "Drop: many", "Port: NI:1 PO:2"))
                .isEmpty(),
        )
    }

    @Test
    fun `hop matrix rows need exactly as many numbers as their hop start allows`() {
        val rows =
            parseHopMatrix(listOf("S\\U: 0 1 2 3 4 5 6 7", "S0: 5", "S2: 1 2 3", "S3: 1 23 4", "S7: 1 2 3 4 5 6 7 8"))
        assertEquals(listOf(5L), rows[0])
        assertEquals(listOf(1L, 2L, 3L), rows[2])
        assertNull(rows[3])
        assertEquals(8, rows[7]?.size)
    }

    @Test
    fun `share reports are read line by line`() {
        val chip = parseChipStats(listOf("JT LCS: n=1000 (~0d)", "TX 1.5% (15)", "RX 90.0% (900)", "IDLE 3.0% (30)"))
        assertEquals(listOf("TX", "RX"), chip.map { it.label })
        assertEquals(0.9f, chip[1].fraction)
        val channels = parseChannelStats(listOf("Total: 10 pkts (1.2KB)", "Ch0(LongFast): 7 pkts (70.0%) 900B (75.0%)"))
        assertEquals("0 LongFast", channels.single().label)
        assertEquals(0.45f, parseHeap(listOf("JT HEAP:", "U:450(45%) F:550", "MaxBlk:300")).single().fraction)
    }

    @Test
    fun `macro and cron lists are read from paged rows only`() {
        assertEquals(
            listOf(NexusMacro("night", "SETROLE MUTE RAM;SAVE")),
            parseMacroList(listOf("JT Macros:", "night: SETROLE MUTE RAM;SAVE")),
        )
        val job = parseCronList(listOf("JT CRON Table:", "[2] SCH:27000 -> MR night", "[9] PER:60 -> X")).single()
        assertEquals(NexusCronJob(2, "SCH", 27000, "MR night"), job)
        assertEquals("07:30", job.dailyTime())
    }

    @Test
    fun `macro and cron commands are built only when the firmware would take them`() {
        assertEquals("MACRO SET night SETROLE MUTE RAM", macroSetCommand(" night ", "SETROLE MUTE RAM"))
        assertNull(macroSetCommand("twelve_chars", "INFO"))
        assertNull(macroSetCommand("two words", "INFO"))
        assertNull(macroSetCommand("a", "x".repeat(128)))
        assertEquals("CRON ADD PER 60 INFO", cronAddCommand(NexusCronMode.PERIOD, "60", "INFO", 0))
        assertNull(cronAddCommand(NexusCronMode.PERIOD, "59", "INFO", 0))
        assertEquals("CRON ADD SCH 7:05 INFO", cronAddCommand(NexusCronMode.DAILY, "7:05", "INFO", 0))
        assertNull(cronAddCommand(NexusCronMode.DAILY, "24:00", "INFO", 0))
        assertEquals("CRON ADD AT 2000 INFO", cronAddCommand(NexusCronMode.ONCE, "2000", "INFO", 1000))
        assertNull(cronAddCommand(NexusCronMode.ONCE, "1000", "INFO", 1000))
        assertNull(cronAddCommand(NexusCronMode.PERIOD, "60", "x".repeat(64), 0))
    }

    @Test
    fun `fake position always uses a dot and six decimals`() {
        assertEquals("FAKEPOS 40.416775 -3.703790 650", fakePositionCommand(40.416775, -3.70379, 650, null))
        assertEquals("FAKEPOS -0.500000 0.000001 0 C 2", fakePositionCommand(-0.5, 0.000001, 0, 2))
        assertNull(fakePositionCommand(91.0, 0.0, 0, null))
        assertNull(fakePositionCommand(0.0, 0.0, 0, 8))
        assertNull(fakePositionCommand(null, 0.0, 0, null))
    }

    @Test
    fun `diff lists removed and added lines around what stayed`() {
        val diff = diffLines(listOf("a", "b", "c"), listOf("a", "x", "c", "d"))
        assertEquals(
            listOf(
                NexusDiffLine(NexusDiffLine.Kind.SAME, "a"),
                NexusDiffLine(NexusDiffLine.Kind.REMOVED, "b"),
                NexusDiffLine(NexusDiffLine.Kind.ADDED, "x"),
                NexusDiffLine(NexusDiffLine.Kind.SAME, "c"),
                NexusDiffLine(NexusDiffLine.Kind.ADDED, "d"),
            ),
            diff,
        )
    }

    @Test
    fun `fleet differences list only the switches nodes disagree on`() {
        val readings = listOf(NexusMaskReading(1, "A", 0b0011, 0), NexusMaskReading(2, "B", 0b0001, 0))
        val difference = nexusFleetDifferences(NexusMaskKind.DROPS, readings).single()
        assertEquals("POSITION", difference.bit.name)
        assertEquals(listOf("A"), difference.on)
        assertEquals(listOf("B"), difference.off)
        assertTrue(nexusFleetDifferences(NexusMaskKind.DROPS, readings.take(1)).isEmpty())
    }

    @Test
    fun `a report with no readable row has no layout`() {
        assertNull(nexusReportLayout(NexusReportKind.HEAP, answer("🔴 JT: Unknown command 'HEAP'")))
        assertNotNull(
            nexusReportLayout(
                NexusReportKind.HEAP,
                answer("🔴 JT HEAP:\nU:450(45%) F:550\nMaxBlk:300\nFrag:54% (Contig)"),
            ),
        )
    }
}
