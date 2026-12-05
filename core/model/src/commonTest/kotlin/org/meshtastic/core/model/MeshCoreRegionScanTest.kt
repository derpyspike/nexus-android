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
package org.meshtastic.core.model

import okio.ByteString.Companion.decodeHex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The frames carry transport codes computed with Python's hashlib and hmac, not with the app. Python also found which
 * guessed names fit each frame by chance: `#gf-mitte` fits the aa05 frame although it was coded for another region.
 */
class MeshCoreRegionScanTest {
    private val suffix = "00112233445566778899"

    private fun frame(hex: String) = MeshCoreFrameParser.parse(hex.decodeHex())!!

    private val madrid1 = frame("146e10000000aa01$suffix")
    private val madrid1Relayed = frame("146e10000001abaa01$suffix")
    private val madrid2 = frame("14716c000000aa02$suffix")
    private val es = frame("14a6f8000000aa03$suffix")
    private val miPueblo = frame("1420f1000000aa04$suffix")
    private val chanceFit = frame("14b48d000000aa05$suffix")
    private val unknown = frame("143dcc000000aa06$suffix")

    @Test
    fun `guessed names are found and copies of one flood count once`() {
        val scan = MeshCoreRegionScanner.scan(listOf(madrid1, madrid1Relayed, madrid2, es), MESHCORE_KNOWN_REGIONS)

        assertEquals(3, scan.scopedPackets)
        assertEquals(
            listOf(MeshCoreRegionHit("#madrid", 2, typed = false), MeshCoreRegionHit("#es", 1, typed = false)),
            scan.hits,
        )
        assertTrue(scan.hits.first().likely)
        assertEquals(0, scan.unexplained)
    }

    @Test
    fun `a single chance fit is not likely and an unknown code stays unexplained`() {
        val scan = MeshCoreRegionScanner.scan(listOf(chanceFit, unknown), MESHCORE_KNOWN_REGIONS)

        assertEquals(listOf(MeshCoreRegionHit("#gf-mitte", 1, typed = false)), scan.hits)
        assertFalse(scan.hits.single().likely)
        assertEquals(1, scan.unexplained)
    }

    @Test
    fun `a typed name is tried and trusted with one packet`() {
        val scan = MeshCoreRegionScanner.scan(listOf(miPueblo), MESHCORE_KNOWN_REGIONS, typed = listOf("mi-pueblo"))

        assertEquals(listOf(MeshCoreRegionHit("#mi-pueblo", 1, typed = true)), scan.hits)
        assertTrue(scan.hits.single().likely)
    }

    @Test
    fun `unscoped frames are not counted`() {
        val unscoped = frame("14000000000011223344556677")

        assertEquals(0, MeshCoreRegionScanner.scan(listOf(unscoped), MESHCORE_KNOWN_REGIONS).scopedPackets)
    }

    @Test
    fun `saved names join the built-in regions`() {
        val regions = meshCoreRegionsWith(listOf("#madrid", "#es"))

        assertEquals(listOf("#es", "#es-centro", "#de", "#de-sued", "#europe", "#madrid"), regions.map { it.name })
        assertEquals("#madrid", madrid2.detectRegion(regions)?.name)
    }

    @Test
    fun `the guess list holds countries with compass parts and local names`() {
        val names = MeshCoreRegionCandidates.names

        assertEquals(6079, names.size)
        assertTrue("es-centro" in names && "de-sued" in names && "madrid" in names && "de-bw" in names)
        assertEquals(names.size, names.toSet().size)
    }
}
