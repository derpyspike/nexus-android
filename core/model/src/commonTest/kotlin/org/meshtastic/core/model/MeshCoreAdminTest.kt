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
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Every expected value here was computed outside the app: keys with OpenSSL (Ed25519 public keys, X25519), the
 * Montgomery conversion with Python integers, AES with OpenSSL and the MAC with Python's hmac (scratchpad
 * `mc/vectors.py`).
 */
class MeshCoreAdminTest {
    private val seedA = "0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f20".decodeHex().toByteArray()
    private val seedB = "65666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f8081828384".decodeHex().toByteArray()
    private val me = MeshCoreIdentity.fromSeed(seedA)
    private val repeater = MeshCoreIdentity.fromSeed(seedB)
    private val secret = "f4220c7019c0ae5bb8011a5058e871f1166b777d2903d5c3a4793d9a9b084940".decodeHex()
    private val ts = 1_796_150_000L

    @Test
    fun `the public key matches RFC 8032 test 1`() {
        val seed = "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60".decodeHex().toByteArray()

        assertEquals(
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a",
            MeshCoreIdentity.fromSeed(seed).publicKey.hex(),
        )
    }

    @Test
    fun `keys and the shared secret match OpenSSL`() {
        assertEquals("79b5562e8fe654f94078b112e8a98ba7901f853ae695bed7e0e3910bad049664", me.publicKey.hex())
        assertEquals(
            "70788f1a0cea001a2631dae5d05dbd062008d5b30f50b9e29beb2a7822289044" +
                "573dfc9b6ffeb1c786a16349e70f9836876a743c31c0a7a2a70727a852eec372",
            me.privateKey.hex(),
        )
        assertEquals("da29e95b02e00ffa15645775fb1d2ba222a1943395eea06b94e2c057b7be69d0", repeater.publicKey.hex())
        assertEquals(secret, me.sharedSecret(repeater.publicKey))
        assertEquals(secret, repeater.sharedSecret(me.publicKey))
    }

    @Test
    fun `X25519 matches RFC 7748`() {
        val scalar = "a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4".decodeHex().toByteArray()
        val u = "e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c".decodeHex().toByteArray()

        assertEquals(
            "c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552",
            Curve25519.x25519(scalar, u).toByteString().hex(),
        )
    }

    @Test
    fun `a stored identity is only restored when its keys belong together`() {
        assertEquals(me, MeshCoreIdentity.restore(me.publicKey, me.privateKey))
        assertNull(MeshCoreIdentity.restore(repeater.publicKey, me.privateKey))
        assertNull(MeshCoreIdentity.restore(me.publicKey, me.privateKey.substring(0, 32)))
        assertTrue(MeshCoreIdentity.generate().let { MeshCoreIdentity.restore(it.publicKey, it.privateKey) != null })
    }

    @Test
    fun `a zero public key gives no secret`() {
        // y = 1 is the neutral point; its Montgomery u is 0, so X25519 yields all zeros.
        assertNull(me.sharedSecret(("01" + "00".repeat(31)).decodeHex()))
        assertNull(me.sharedSecret("00".decodeHex()))
    }

    @Test
    fun `AES encryption matches the FIPS-197 example and round-trips`() {
        val key = "000102030405060708090a0b0c0d0e0f".decodeHex().toByteArray()
        val plain = "00112233445566778899aabbccddeeff".decodeHex().toByteArray()

        assertEquals("69c4e0d86a7b0430d8cdb78070b4c55a", Aes128.encryptEcb(key, plain)?.toByteString()?.hex())
        val text = "padded to two blocks".encodeToByteArray()
        val sealed = Aes128.encryptEcb(key, text)!!
        assertEquals(32, sealed.size)
        assertContentEquals(text.copyOf(32), Aes128.decryptEcb(key, sealed))
    }

    @Test
    fun `the login frame matches the reference byte for byte`() {
        val frame = MeshCoreAdminFrames.login(me, repeater.publicKey, secret, ts, "password", roomServer = false)

        assertEquals(
            LOGIN_FRAME,
            frame.hex(),
        )
    }

    @Test
    fun `status request and CLI frames match the reference`() {
        val direct = MeshCoreRoute.Direct(0x02, "aabb".decodeHex())

        assertEquals(
            "0202aabbda793d534dd3ac1a3544dc9b4b2f102f4a44ae76",
            MeshCoreAdminFrames.request(me, repeater.publicKey, secret, ts + 1, MeshCoreRequest.GET_STATUS, direct)
                .hex(),
        )
        assertEquals(
            "0900da79216d51966aad824fcd9f4dac52c853469971",
            MeshCoreAdminFrames.cli(me, repeater.publicKey, secret, ts + 2, "ver", MeshCoreRoute.Flood()).hex(),
        )
    }

    @Test
    fun `a login answer inside a PATH gives the reply and the route`() {
        val frame = "2101cc79da22b4ccf854e3505101415dae3fbd6fe50aa1ab00ceab81efa5fd405a49a2e80a2d99".decodeHex()

        val message = readMeshCoreAdminFrame(frame, me, mapOf(repeater.publicKey to secret))

        assertIs<MeshCoreAdminMessage.Response>(message)
        assertEquals(MeshCoreRoute.Direct(0x02, "aabb".decodeHex()), message.learnedRoute)
        assertEquals(
            MeshCoreLoginReply(1_796_150_003, isAdmin = true, permissions = 3, firmwareLevel = 2),
            readMeshCoreLoginReply(message.data),
        )
    }

    @Test
    fun `a status response is read field by field`() {
        val frame = STATUS_FRAME.decodeHex()

        val message = readMeshCoreAdminFrame(frame, me, mapOf(repeater.publicKey to secret))

        assertIs<MeshCoreAdminMessage.Response>(message)
        assertEquals(ts + 1, message.tag)
        val status = assertNotNull(MeshCoreRepeaterStatus.read(message.data))
        assertEquals(4012, status.batteryMillivolts)
        assertEquals(-118, status.noiseFloor)
        assertEquals(-97, status.lastRssi)
        assertEquals(86_400L, status.uptimeSeconds)
        assertEquals(-6.5f, status.lastSnr)
        assertEquals(40, status.floodDuplicates)
        assertEquals(1_800L, status.receiveAirTimeSeconds)
        assertEquals(3L, status.receiveErrors)
    }

    @Test
    fun `a CLI answer is read as text without its padding`() {
        val frame = CLI_REPLY_FRAME.decodeHex()

        val message = readMeshCoreAdminFrame(frame, me, mapOf(repeater.publicKey to secret))

        assertEquals(
            MeshCoreAdminMessage.Text(
                repeater.publicKey,
                1_796_150_010,
                MESHCORE_TXT_TYPE_CLI,
                "v1.18.0-test (Build: 15-Oct-2026)",
            ),
            message,
        )
    }

    @Test
    fun `frames for someone else or with a wrong MAC are ignored`() {
        val cli = CLI_REPLY_FRAME
        val tampered = cli.dropLast(2) + "ef"

        assertNull(readMeshCoreAdminFrame(tampered.decodeHex(), me, mapOf(repeater.publicKey to secret)))
        assertNull(readMeshCoreAdminFrame(cli.decodeHex(), repeater, mapOf(me.publicKey to secret)))
        assertNull(readMeshCoreAdminFrame(cli.decodeHex(), me, emptyMap()))
    }

    @Test
    fun `an old OK login answer is still accepted`() {
        val reply =
            readMeshCoreLoginReply(
                (byteArrayOf(1, 2, 3, 4) + "OK".encodeUtf8().toByteArray() + ByteArray(10)).toByteString(),
            )

        assertEquals(MeshCoreLoginReply(0x04030201, isAdmin = false, permissions = 0, firmwareLevel = null), reply)
        assertNull(readMeshCoreLoginReply(ByteArray(16) { 7 }.toByteString()))
    }

    @Test
    fun `a frame is cut into JRAW chunks the parser reads back`() {
        val frame = ByteArray(300) { it.toByte() }.toByteString()

        val chunks = encodeRawTunnelChunks(RawTunnelKind.MESHCORE, 9, frame)
        val parsed = chunks.map { assertNotNull(parseRawTunnelChunk(it)) }

        assertEquals(listOf(0, 1), parsed.map { it.index })
        assertEquals(listOf(2, 2), parsed.map { it.count })
        assertEquals(frame, (parsed[0].bytes.toByteArray() + parsed[1].bytes.toByteArray()).toByteString())
        assertEquals(1, encodeRawTunnelChunks(RawTunnelKind.MESHCORE, 1, "0102".decodeHex()).size)
        assertTrue(encodeRawTunnelChunks(RawTunnelKind.MESHCORE, 1, ByteArray(495).toByteString()).isEmpty())
    }
}

private const val LOGIN_FRAME =
    "1d00da79b5562e8fe654f94078b112e8a98ba7901f853ae695bed7e0e3910bad04966475ca4966c4" + "689ebf85d34cf7bdb73643d0b7"
private const val STATUS_FRAME =
    "050079da24568d436e7ff7e45cabf35ee19aab03cd77016e61f9f51e8b7562113e89d019391b9527" +
        "0fbae32e9d2c66b4c353fe733b61125fe3bb49dc00e8b20e8e0ae27dbaad"
private const val CLI_REPLY_FRAME =
    "094079da9e5cdd55c27101dc4f6fce9d228d8be07b7d03485185d24366126a00e11be03b6fd2d608" + "f2fed7bbe74b5b37f67a4e12b7ee"
