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
package org.meshtastic.core.data.companion

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.CompanionChannel
import org.meshtastic.core.model.CompanionConversation
import org.meshtastic.core.model.CompanionData
import org.meshtastic.core.model.CompanionDelivery
import org.meshtastic.core.model.CompanionProfile
import org.meshtastic.core.model.MESHCORE_KNOWN_CHANNELS
import org.meshtastic.core.model.MESHCORE_PUBLIC_KEY_HEX
import org.meshtastic.core.model.MeshCoreCompanionFrames
import org.meshtastic.core.model.MeshCoreCompanionMessage
import org.meshtastic.core.model.MeshCoreIdentity
import org.meshtastic.core.model.MeshCoreRoute
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.core.model.readMeshCoreCompanionFrame
import org.meshtastic.core.repository.CompanionSendResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CompanionEngineTest {
    private val me = MeshCoreIdentity.fromSeed(ByteArray(32) { (it + 1).toByte() })
    private val peer = MeshCoreIdentity.fromSeed(ByteArray(32) { (it + 0x65).toByte() })
    private val secret = "f4220c7019c0ae5bb8011a5058e871f1166b777d2903d5c3a4793d9a9b084940".decodeHex()
    private var now = 1_764_950_000_000L
    private var ids = 0

    private fun engine(profile: CompanionProfile = CompanionProfile(name = "Ditto")) =
        CompanionEngine(me, CompanionData(profile = profile), { now }, { "m${ids++}" })

    private fun heard(frame: ByteString) = RawTunnelPacket(
        uuid = "u",
        logUuid = null,
        receivedDate = now,
        kind = RawTunnelKind.MESHCORE,
        sequence = 1,
        frame = frame,
        meshCore = null,
        rssi = -90,
        snr = 6.5f,
        frequencyError = null,
        codingRate = null,
        fromNum = 1,
        channel = 0,
    )

    private fun CompanionEngine.knowPeer() =
        receive(heard(MeshCoreCompanionFrames.advert(peer, 1_764_000_000L, "Jenny", zeroHop = false)))

    @Test
    fun `a signed advert adds the contact a newer one updates it auto-add off ignores strangers`() {
        val engine = engine()
        engine.knowPeer()
        assertEquals(listOf("Jenny"), engine.data.contacts.map { it.name })

        engine.receive(heard(MeshCoreCompanionFrames.advert(peer, 1_764_000_100L, "Jenny Base", zeroHop = true)))
        assertEquals("Jenny Base", engine.data.contacts.single().name)

        val shy = engine(CompanionProfile(name = "Ditto", autoAdd = false))
        shy.knowPeer()
        assertTrue(shy.data.contacts.isEmpty())
    }

    @Test
    fun `a flooded DM is stored once and always answered with a PATH carrying the ACK`() {
        val engine = engine()
        engine.knowPeer()
        val dm = "0902aabb79da595fede7122dbb26fc506ce365181f9ee5e9".decodeHex()

        val answers = engine.receive(heard(dm))
        val again = engine.receive(heard(dm))

        assertEquals("2100da79cbadc61d498d6e269f328a98ab17764057cb", answers.single().frame.hex())
        assertEquals(1, again.size)
        val message = engine.data.messages.single()
        assertEquals("hi Ditto", message.text)
        assertEquals("Jenny", message.sender)
        assertEquals(CompanionDelivery.RECEIVED, message.delivery)
        assertEquals(2, message.hops)
        assertEquals(1, engine.data.unread(CompanionConversation.dm(peer.publicKey.hex())))
    }

    @Test
    fun `our DM floods first the PATH answer delivers it and the next one goes direct`() {
        val engine = engine()
        engine.knowPeer()
        val sent = assertIs<CompanionEngine.Built.Ok>(engine.text(peer.publicKey.hex(), "hola"))
        assertEquals(0x09, sent.send.frame[0].toInt())

        // The peer reads it and answers along the path it came (two repeaters).
        val read =
            assertIs<MeshCoreCompanionMessage.Text>(
                readMeshCoreCompanionFrame(sent.send.frame, peer, mapOf(me.publicKey to secret)),
            )
        assertEquals("hola", read.text)
        now += 1_500
        val answer =
            MeshCoreCompanionFrames.pathReturn(
                peer,
                me.publicKey,
                secret,
                MeshCoreRoute.Direct(2, "1122".decodeHex()),
                read.ack,
            )
        engine.receive(heard(answer))

        val message = engine.data.messages.single()
        assertEquals(CompanionDelivery.DELIVERED, message.delivery)
        assertEquals(1_500L, message.roundTripMillis)
        assertEquals("1122", engine.data.contacts.single().outPathHex)
        val next = assertIs<CompanionEngine.Built.Ok>(engine.text(peer.publicKey.hex(), "otra"))
        assertEquals(0x0A, next.send.frame[0].toInt())
    }

    @Test
    fun `an unanswered DM is retried a direct route is dropped and it fails after three attempts`() {
        val engine = engine()
        engine.knowPeer()
        engine.receive(
            heard(
                MeshCoreCompanionFrames.pathReturn(
                    peer,
                    me.publicKey,
                    secret,
                    MeshCoreRoute.Direct(1, "77".decodeHex()),
                    "00000000".decodeHex(),
                ),
            ),
        )
        val first = assertIs<CompanionEngine.Built.Ok>(engine.text(peer.publicKey.hex(), "hola")).send

        val second = engine.retry(first.retry!!)!!
        assertNull(engine.data.contacts.single().outPathHex)
        assertEquals(0x09, second.frame[0].toInt())
        val third = engine.retry(second.retry!!)!!
        assertNull(engine.retry(third.retry!!))

        val message = engine.data.messages.single()
        assertEquals(CompanionDelivery.FAILED, message.delivery)
        assertEquals(3, message.attempts)
        // A late answer to the first attempt changes nothing.
        assertNull(engine.retry(first.retry!!))
    }

    @Test
    fun `a bare ACK for the attempt in flight delivers the DM`() {
        val engine = engine()
        engine.knowPeer()
        val sent = assertIs<CompanionEngine.Built.Ok>(engine.text(peer.publicKey.hex(), "hola")).send
        val ack = engine.data.messages.single().ackHex!!.decodeHex()

        engine.receive(heard(MeshCoreCompanionFrames.ack(ack, MeshCoreRoute.Flood())))

        assertEquals(CompanionDelivery.DELIVERED, engine.data.messages.single().delivery)
        assertNull(engine.retry(sent.retry!!))
    }

    @Test
    fun `channel messages need a name count our echoes and store others once`() {
        assertEquals(
            CompanionSendResult.NO_NAME,
            assertIs<CompanionEngine.Built.Refused>(
                engine(CompanionProfile()).channelText(MESHCORE_PUBLIC_KEY_HEX, "x"),
            )
                .reason,
        )
        val engine = engine()
        val sent = assertIs<CompanionEngine.Built.Ok>(engine.channelText(MESHCORE_PUBLIC_KEY_HEX, "hola mesh")).send

        engine.receive(heard(sent.frame))
        engine.receive(heard(sent.frame))
        val other =
            MeshCoreCompanionFrames.groupText(MESHCORE_KNOWN_CHANNELS.first(), 1_764_949_000L, "Eevee", "buenas")
        engine.receive(heard(other))
        engine.receive(heard(other))

        val (own, theirs) = engine.data.messages.partition { it.outgoing }
        assertEquals(2, own.single().echoes)
        assertEquals("Eevee", theirs.single().sender)
        assertEquals("buenas", theirs.single().text)
    }

    @Test
    fun `channel sends follow the default region unless the channel says otherwise`() {
        val engine = engine(CompanionProfile(name = "Ditto", pathHashSize = 2, regionScope = "#es"))
        fun sent() = org.meshtastic.core.model.MeshCoreFrameParser.parse(
            assertIs<CompanionEngine.Built.Ok>(engine.channelText(MESHCORE_PUBLIC_KEY_HEX, "hola")).send.frame,
        )!!

        val scoped = sent()
        assertEquals(0, scoped.routeType)
        assertEquals(2, scoped.pathHashSize)
        assertEquals("#es", engine.data.messages.last().region)

        engine.setData { d -> d.copy(channels = d.channels.map { it.copy(regionScope = CompanionChannel.NO_REGION) }) }
        assertEquals(1, sent().routeType)
        engine.setData { d -> d.copy(channels = d.channels.map { it.copy(regionScope = "#de") }) }
        assertEquals(
            "#de",
            engine.data.messages.last().let {
                sent()
                engine.data.messages.last().region
            },
        )
    }

    @Test
    fun `a flooded DM follows the contact region over the default one`() {
        val engine = engine(CompanionProfile(name = "Ditto", regionScope = "#es"))
        engine.knowPeer()
        val key = peer.publicKey.hex()
        fun sent() = org.meshtastic.core.model.MeshCoreFrameParser.parse(
            assertIs<CompanionEngine.Built.Ok>(engine.text(key, "hola")).send.frame,
        )!!

        assertEquals(0, sent().routeType)
        assertEquals("#es", engine.data.messages.last().region)
        engine.setData { d -> d.copy(contacts = d.contacts.map { it.copy(regionScope = CompanionChannel.NO_REGION) }) }
        assertEquals(1, sent().routeType)
        engine.setData { d -> d.copy(contacts = d.contacts.map { it.copy(regionScope = "#de") }) }
        assertEquals(0, sent().routeType)
        assertEquals("#de", engine.data.messages.last().region)
    }

    @Test
    fun `a heard channel message keeps its path radio readings and copies`() {
        val engine = engine()
        val scoped =
            MeshCoreCompanionFrames.groupText(
                MESHCORE_KNOWN_CHANNELS.first(),
                1_764_949_000L,
                "Eevee",
                "buenas",
                MeshCoreRoute.Flood(region = org.meshtastic.core.model.MeshCoreRegion.hashtag("#es")),
            )
        engine.receive(heard(scoped).copy(frequencyError = 1200f, codingRate = 1, sfTier = 0x38))
        engine.receive(heard(scoped))

        val message = engine.data.messages.single()
        assertEquals("#es", message.region)
        assertEquals(0, message.routeType)
        assertEquals(1, message.hashSize)
        assertEquals(1200f, message.frequencyError)
        assertEquals(1, message.codingRate)
        assertEquals(0x38, message.sfTier)
        assertEquals(2, message.copies)
    }
}
