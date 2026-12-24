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

/** The replies are the ones OxiMesh prints (`preset_scan.rs`, `commands/sleep.rs`). */
class NexusScanSleepTest {

    private fun exchange(command: String, vararg replies: Pair<Int, String>) = NexusExchange(
        uuid = 1,
        command = command,
        target = NexusTarget.Local,
        sentAt = 0,
        replies =
        replies.mapIndexed { i, (node, text) -> NexusReply(i.toLong(), i.toLong(), node, "N$node", text) },
    )

    @Test
    fun aScanResultIsRead() {
        val scan =
            assertNotNull(
                parseNexusPresetScan(
                    "🔴 OM PSCAN SFNARROW 5m\n869.618M/62k SF7\nNoise avg -112.0 sd 0.5 min -113 max -90\n" +
                        "MT 1 MC 2 RN 3 ? 4 bad 5\nBest -84dBm 9.5dB",
                ),
            )
        assertEquals("SFNARROW", scan.preset)
        assertEquals(5, scan.minutes)
        assertNull(scan.step)
        assertEquals("869.618M/62k SF7", scan.link)
        assertEquals(NexusScanNoise(-112f, 0.5f, -113, -90), scan.noise)
        assertEquals(NexusScanPackets(1, 2, 3, 4, 5), scan.packets)
        assertEquals("-84dBm 9.5dB", scan.best)
    }

    @Test
    fun aSweepStepAndARefusedPresetAreRead() {
        val step =
            assertNotNull(
                parseNexusPresetScan(
                    "OM PSWEEP 3/46 LONGFAST 10m\n869.525M/250k SF11 (sync 2B only)\n" +
                        "MT 0 MC 0 RN 0 ? 0 bad 0\nNext LONGTURBO in 5m",
                ),
            )
        assertEquals("3/46", step.step)
        assertNull(step.noise)
        assertNull(step.best)
        assertEquals(0, step.packets?.total)
        val refused =
            assertNotNull(parseNexusPresetScan("OM PSCAN LF24 5m\n2403.000M/812k SF11\nNot possible on this radio"))
        assertNull(refused.packets)
        assertNull(parseNexusPresetScan("OM: PresetScan LONGFAST START. Off the mesh for 5 min."))
    }

    @Test
    fun sleepSettingsAreReadFromOneNodeOnly() {
        val battery =
            "OM BATSLEEP: ON\nOn battery below 3100 mV for 10 min: sleeps until the button\nRun /nexus SAVE to persist"
        val winter = "🔴 OM WINTER: sleeps 22:00-07:00 local\nNow 21:13, sleeps in 47m"
        val state =
            assertNotNull(
                nexusSleepState(
                    listOf(exchange("BATSLEEP ON", 1 to battery), exchange("WINTER", 1 to winter)),
                    NexusTarget.Local,
                ),
            )
        assertEquals(true, state.batterySleep)
        assertEquals(NexusSleepWindow("22:00", "07:00", "local"), state.winter?.window)
        assertEquals(NexusSleepAnswer.Winter(null), parseNexusSleep("OM WINTER: OFF\nRun /nexus SAVE to persist"))
        assertEquals(NexusSleepAnswer.NotSupported, parseNexusSleep("OM SDS: not on this board"))
        assertNull(parseNexusSleep("OM WINTER: give the window as hh:mm-hh:mm, or OFF"))
        val two = listOf(exchange("BATSLEEP", 1 to "OM BATSLEEP: ON", 2 to "OM BATSLEEP: OFF"))
        assertNull(nexusSleepState(two, NexusTarget.Local))
    }

    @Test
    fun timesPresetsAndCommands() {
        assertEquals("07:05", nexusClockOrNull(" 7:05 "))
        listOf("24:00", "7:60", "7", "").forEach { assertNull(nexusClockOrNull(it), it) }
        assertEquals("SFNARROW", nexusPresetNameOrNull("sfnarrow "))
        assertNull(nexusPresetNameOrNull("two words"))
        assertEquals("PRESETSCAN LONGFAST 5", NexusScanCommands.scan("LONGFAST", 5))
        assertEquals("SDS 5400", NexusSleepCommands.sleep(90))
        assertEquals("WINTER 22:00-07:00", NexusSleepCommands.winter("22:00", "07:00"))
    }
}
