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
import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Expected frames come from an independent Python reference built on pynacl and cryptography. */
class MeshCoreCompanionTest {
    private val me = MeshCoreIdentity.fromSeed(ByteArray(32) { (it + 1).toByte() })
    private val peer = MeshCoreIdentity.fromSeed(ByteArray(32) { (it + 0x65).toByte() })
    private val secret = "f4220c7019c0ae5bb8011a5058e871f1166b777d2903d5c3a4793d9a9b084940".decodeHex()
    private val timestamp = 1_764_950_000L

    @Test
    fun `signatures match RFC 8032 tests 1 and 2`() {
        val one =
            MeshCoreIdentity.fromSeed(
                "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60".decodeHex().toByteArray(),
            )
        assertEquals(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46b" +
                "d25bf5f0595bbe24655141438e7a100b",
            one.sign(ByteArray(0)).hex(),
        )
        val two =
            MeshCoreIdentity.fromSeed(
                "4ccd089b28ff96da9db6c346ec114e0f5b8a319f35aba624da8cf6ed4fb8a6fb".decodeHex().toByteArray(),
            )
        val signature = two.sign(byteArrayOf(0x72))
        assertEquals(
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c" +
                "387b2eaeb4302aeeb00d291612bb0c00",
            signature.hex(),
        )
        assertTrue(verifyMeshCoreSignature(two.publicKey, byteArrayOf(0x72), signature))
        assertFalse(verifyMeshCoreSignature(two.publicKey, byteArrayOf(0x73), signature))
        assertFalse(verifyMeshCoreSignature(one.publicKey, byteArrayOf(0x72), signature))
    }

    @Test
    fun `a zero-hop advert with position is signed and matches the reference`() {
        val frame = MeshCoreCompanionFrames.advert(me, timestamp, "Ditto", 40_416_800, -3_703_800, zeroHop = true)

        assertEquals(ADVERT, frame.hex())
        val info = MeshCoreFrameParser.parse(frame)!!
        assertEquals("Ditto", info.nodeName)
        assertEquals(MeshCoreNodeType.CHAT, info.nodeType)
        assertTrue(isMeshCoreAdvertSigned(info.payload))
        val forged = info.payload.toByteArray().also { it[it.size - 1] = 'x'.code.toByte() }.toByteString()
        assertFalse(isMeshCoreAdvertSigned(forged))
    }

    @Test
    fun `a DM matches the reference and its ACK code`() {
        val out =
            MeshCoreCompanionFrames.text(
                me,
                peer.publicKey,
                secret,
                timestamp,
                attempt = 1,
                text = "hola bestie 💜",
                route = MeshCoreRoute.Flood(),
            )

        assertEquals(
            "0900da79e2bd817786515946e4dcc64390ea2542cb60ab602d2a3ba89c77568629ed726254d9",
            out.frame.hex(),
        )
        assertEquals("26cfa8eb", out.ack.hex())
        assertEquals("0d0026cfa8eb", MeshCoreCompanionFrames.ack(out.ack, MeshCoreRoute.Flood()).hex())
    }

    @Test
    fun `a flooded DM for us gives the text the ACK code and the path for the answer`() {
        val message = readMeshCoreCompanionFrame(DM_FROM_PEER.decodeHex(), me, mapOf(peer.publicKey to secret))

        val text = assertIs<MeshCoreCompanionMessage.Text>(message)
        assertEquals("hi Ditto", text.text)
        assertEquals(timestamp + 5, text.timestamp)
        assertEquals(MeshCoreTextType.PLAIN, text.textType)
        assertEquals("22b0dca4", text.ack.hex())
        assertEquals(MeshCoreRoute.Direct(0x02, "aabb".decodeHex()), text.floodPath)

        val answer = MeshCoreCompanionFrames.pathReturn(me, peer.publicKey, secret, text.floodPath!!, text.ack)
        assertEquals("2100da79cbadc61d498d6e269f328a98ab17764057cb", answer.hex())
    }

    @Test
    fun `the peer reads our PATH answer as a route with the ACK`() {
        val message =
            readMeshCoreCompanionFrame(
                "2100da79cbadc61d498d6e269f328a98ab17764057cb".decodeHex(),
                peer,
                mapOf(me.publicKey to secret),
            )

        val path = assertIs<MeshCoreCompanionMessage.Path>(message)
        assertEquals(MeshCoreRoute.Direct(0x02, "aabb".decodeHex()), path.route)
        assertEquals("22b0dca4", path.ack?.hex())
    }

    @Test
    fun `a bare ACK is read whoever it is for other DMs are not`() {
        assertEquals(
            MeshCoreCompanionMessage.Ack("26cfa8eb".decodeHex()),
            readMeshCoreCompanionFrame("0d0026cfa8eb".decodeHex(), me, emptyMap()),
        )
        // Our own DM to the peer is not addressed to us.
        val ours = MeshCoreCompanionFrames.text(me, peer.publicKey, secret, timestamp, 0, "x", MeshCoreRoute.Flood())
        assertNull(readMeshCoreCompanionFrame(ours.frame, me, mapOf(peer.publicKey to secret)))
    }

    @Test
    fun `a Public channel message matches the reference and decodes back`() {
        val public = MESHCORE_KNOWN_CHANNELS.first()

        val frame = MeshCoreCompanionFrames.groupText(public, timestamp, "Ditto", "hola mesh")

        assertEquals(GROUP, frame.hex())
        val decoded = decodeMeshCoreGroupText(MeshCoreFrameParser.parse(frame)!!.payload)
        assertEquals("Ditto", decoded?.sender)
        assertEquals("hola mesh", decoded?.text)
    }

    @Test
    fun `a scoped flood carries the region code and the chosen hash size`() {
        val region = MeshCoreRegion.hashtag("#es")
        val frame =
            MeshCoreCompanionFrames.groupText(
                MESHCORE_KNOWN_CHANNELS.first(),
                timestamp,
                "Ditto",
                "hola",
                MeshCoreRoute.Flood(hashSize = 2, region = region),
            )

        val info = MeshCoreFrameParser.parse(frame)!!
        assertEquals(0, info.routeType)
        assertEquals(2, info.pathHashSize)
        assertEquals("#es", info.detectRegion()?.name)
        assertEquals("0x40", "0x" + frame[5].toInt().and(0xFF).toString(16))
        assertEquals("hola", decodeMeshCoreGroupText(info.payload)?.text)
    }

    private companion object {
        const val ADVERT =
            "120079b5562e8fe654f94078b112e8a98ba7901f853ae695bed7e0e3910bad049664f0ff3269618dbcc94c9aa226d054c1" +
                "27e5accd8d8c8160afde1263cfe684e2f2d2de11541a42e7f90a378da9cf542b3e212daa3cf585a54ab624e095319fca9b" +
                "e267bd019120b66802087cc7ff446974746f"
        const val DM_FROM_PEER = "0902aabb79da595fede7122dbb26fc506ce365181f9ee5e9"
        const val GROUP = "150011c28703b667497a0a59dced335dac9f64af194aab062964260c9c4252020365742b20"
    }
}
