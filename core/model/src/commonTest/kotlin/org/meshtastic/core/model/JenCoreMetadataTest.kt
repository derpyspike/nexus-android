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

import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JenCoreMetadataTest {

    @Test
    fun `decodes route payload hash size and region from the packed flags`() {
        val flags =
            0x0001 or // is JenCore
                0x0002 or // region scoped
                0x0004 or // path truncated
                (2 shl 3) or // direct
                (0x02 shl 5) or // TXT_MSG
                (2 shl 9) or // 3-byte hashes
                (1 shl 11) // region 1

        val metadata =
            JenCoreMetadata(flags = flags, relayNode = 0xAB12, path = ByteArray(6) { it.toByte() }.toByteString())

        assertTrue(metadata.isJenCore)
        assertTrue(metadata.regionScoped)
        assertTrue(metadata.pathTruncated)
        assertEquals(JenCoreRouteType.DIRECT, metadata.routeType)
        assertEquals(JenCorePayloadType.TXT_MSG, metadata.payloadType)
        assertEquals(3, metadata.hashSize)
        assertEquals(1, metadata.regionIndex)
        assertEquals(2, metadata.pathHops)
        assertEquals(0xAB12, metadata.relayNode)
    }

    @Test
    fun `a path shorter than one hash has no relay`() {
        val metadata = JenCoreMetadata(flags = (2 shl 9), path = byteArrayOf(1, 2).toByteString())

        assertTrue(metadata.hashes().isEmpty())
        assertNull(metadata.relayHash)
        assertEquals(0, metadata.pathHops)
    }

    @Test
    fun `ignores a partial trailing hash`() {
        val metadata = JenCoreMetadata(flags = (1 shl 9), path = ByteArray(5) { it.toByte() }.toByteString())

        assertEquals(2, metadata.hashSize)
        assertEquals(2, metadata.pathHops)
        assertEquals("0203", metadata.relayHash?.hex())
    }

    @Test
    fun `region 7 means no region`() {
        val metadata = JenCoreMetadata(flags = (7 shl 11))

        assertNull(metadata.regionIndex)
    }

    @Test
    fun `an ordinary packet has no metadata`() {
        assertNull(jenCoreMetadata(flags = null, relayNode = null, path = null))
        assertFalse(JenCoreMetadata(flags = 0).isJenCore)
    }
}
