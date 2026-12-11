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
import kotlin.test.assertNull

class MeshCoreShareTest {
    private val key = "79b5562e8fe654f94078b112e8a98ba7901f853ae695bed7e0e3910bad049664".decodeHex()

    @Test
    fun `a contact link round-trips names with spaces and emoji included`() {
        val link = meshCoreContactLink("Jenny Base 💜", key)

        assertEquals(
            "meshcore://contact/add?name=Jenny%20Base%20%F0%9F%92%9C&public_key=${key.hex()}&type=1",
            link,
        )
        assertEquals(MeshCoreShare.Contact("Jenny Base 💜", key, MeshCoreNodeType.CHAT), parseMeshCoreShare(link))
    }

    @Test
    fun `a channel link round-trips and needs a 16-byte secret`() {
        val secret = "8b3387e9c5cdea6ac9e5edbaa115cd72".decodeHex()

        assertEquals(
            MeshCoreShare.Channel("Mesh Madrid", secret),
            parseMeshCoreShare(meshCoreChannelLink("Mesh Madrid", secret)),
        )
        assertNull(parseMeshCoreShare("meshcore://channel/add?name=x&secret=abcd"))
    }

    @Test
    fun `an exported advert is a contact only when its signature holds`() {
        val me = MeshCoreIdentity.fromSeed(ByteArray(32) { (it + 1).toByte() })
        val advert = MeshCoreCompanionFrames.advert(me, 1_764_950_000L, "Ditto", zeroHop = true)

        assertEquals(
            MeshCoreShare.Contact("Ditto", me.publicKey, MeshCoreNodeType.CHAT),
            parseMeshCoreShare("meshcore://${advert.hex()}"),
        )
        val broken = advert.hex().dropLast(2) + "78"
        assertNull(parseMeshCoreShare("meshcore://$broken"))
        assertNull(parseMeshCoreShare("https://example.org"))
    }
}
