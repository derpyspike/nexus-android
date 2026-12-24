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
package org.meshtastic.core.data.mqttbridge

import okio.ByteString.Companion.toByteString
import org.meshtastic.core.repository.MqttBridgeConfig
import org.meshtastic.core.repository.MqttBridgeMirror
import org.meshtastic.core.repository.MqttBridgeRawScope
import org.meshtastic.proto.Data
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.ServiceEnvelope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The cases of Muxtastic's own tests in `muxtastic-core/src/mqtt.rs`, with its `mux-v` ids read as `jen-v`. */
class MqttBridgeRulesTest {
    private fun packet(build: (MeshPacket.Builder) -> Unit): MeshPacket = MeshPacket.Builder().also(build).build()

    @Test
    fun `client ids are stable and bounded`() {
        assertEquals(
            "jen-v1.0.0-d86cbf84-55a0ef813976",
            bridgeClientId("1.0.0", "", 0xD86CBF84.toInt(), "55a0ef813976"),
        )
        val withName = bridgeClientId("1.0.0", "alice", 0xD86CBF84.toInt(), "x")
        assertTrue(withName.startsWith("jen-v1.0.0-alice-d86cbf84"))
        assertTrue(withName.length <= 32)
        val long = bridgeClientId("1.0.0", "x".repeat(80), 1, "y")
        assertTrue(long.length <= 32)
        assertTrue(long.endsWith("00000001"))
        assertEquals("abc", sanitizeClientId("a b\tc"))
        assertEquals("jentastic", sanitizeClientId(""))
    }

    @Test
    fun `broker hosts are normalized as Muxtastic does`() {
        assertEquals("example.com", normalizeBrokerHost("MQTT://Example.COM:1883/path"))
        assertEquals(MqttBridgeConfig.DEFAULT_BROKER, normalizeBrokerHost(""))
        assertEquals(MqttBridgeConfig.DEFAULT_BROKER, normalizeBrokerHost("  "))
        assertEquals(MqttBridgeConfig.DEFAULT_BROKER, normalizeBrokerHost("mqtt://"))
        assertEquals("broker.local", normalizeBrokerHost("broker.local:1883"))
        assertEquals("192.0.2.6", normalizeBrokerHost("192.0.2.6:1883"))
        assertEquals("::1", normalizeBrokerHost("::1"))
        assertEquals("fd7a::1", normalizeBrokerHost("[fd7a::1]"))
        assertEquals("fd7a::1", normalizeBrokerHost("[FD7A::1]:1883"))
        assertEquals("2001:db8::1", normalizeBrokerHost("2001:db8::1"))
        assertEquals("2001:db8::1", normalizeBrokerHost("mqtts://[2001:db8::1]:8883/x"))
        listOf(":1883", "[fd7a::1", "[]", "a:b:c", "mqtt:///path").forEach { odd ->
            assertNotEquals(MqttBridgeConfig.DEFAULT_BROKER, normalizeBrokerHost(odd), odd)
        }
        assertEquals("a:b:c", normalizeBrokerHost("a:b:c"))
    }

    @Test
    fun `topics regions and roots`() {
        assertEquals("msh/2/e/foo", topicUnderRoot("msh", "/2/e/foo"))
        assertEquals("msh/2/e/foo", topicUnderRoot("msh/", "msh/2/e/foo"))
        assertEquals("msh", topicUnderRoot("msh", "msh"))
        assertEquals("msh/mshx/2/e/foo", topicUnderRoot("msh", "mshx/2/e/foo"))
        assertEquals("msh/msh2", topicUnderRoot("msh", "msh2"))

        assertEquals("EU_868", observedRegion("msh", "msh/EU_868/2/e/x"))
        assertNull(observedRegion("msh", "other/EU_868/x"))
        assertEquals("US", resolveRegion("", "US", null))
        assertEquals("EU_868", resolveRegion("", null, null))
        assertEquals("ANZ", resolveRegion("ANZ", "US", "EU_433"))
        assertEquals("EU_433", resolveRegion("", null, "EU_433"))
        assertEquals("US", resolveRegion("", "US", "EU_433"))

        assertEquals("raw/EU_868/!000000ab", rawTopic("raw", "EU_868", 0xAB))
        assertEquals("rawx/EU_868/!d86cbf84", rawTopic("rawx/", "EU_868", 0xD86CBF84.toInt()))
        assertEquals("msh/EU_868/2/e/LongFast/!000000ab", standardTopic("msh", "EU_868", "LongFast", 0xAB))
        assertNull(standardTopic("msh", "EU_868", "", 0xAB))
        assertEquals("jencore/EU_868/!11223344", feedTopic("jencore", "jencore", "EU_868", 0x11223344))
        assertEquals("mine/EU_868/!11223344", feedTopic("mine/", "jencore", "EU_868", 0x11223344))
        assertEquals("adsb/EU_868/!11223344", feedTopic(" ", "adsb", "EU_868", 0x11223344))
    }

    @Test
    fun `standard mirror auto rules`() {
        val public = MqttBridgeConfig.DEFAULT_BROKER
        assertTrue(standardMirrorActive(MqttBridgeMirror.ON, public, public))
        assertFalse(standardMirrorActive(MqttBridgeMirror.OFF, "other", public))
        assertFalse(standardMirrorActive(MqttBridgeMirror.AUTO, public, public))
        assertTrue(standardMirrorActive(MqttBridgeMirror.AUTO, "local.example", public))
        assertFalse(standardMirrorActive(MqttBridgeMirror.AUTO, null, public))
    }

    @Test
    fun `raw scope and transport rules`() {
        assertTrue(matchesRawScope(MqttBridgeRawScope.ALL, true))
        assertFalse(matchesRawScope(MqttBridgeRawScope.UNCOVERED, true))
        assertTrue(matchesRawScope(MqttBridgeRawScope.UNCOVERED, false))
        MeshPacket.TransportMechanism.entries.forEach { transport ->
            assertEquals(
                transport.value in 1..4,
                isLoraTransport(packet { wb -> wb.transport_mechanism = transport }),
                "$transport",
            )
        }
    }

    @Test
    fun `sender OK to MQTT follows the bitfield`() {
        val node = 0x10000001
        fun flagged(from: Int, bitfield: Int?) = packet { wb ->
            wb.from = from
            wb.id = 7
            wb.decoded = Data.Builder().also { d -> d.bitfield = bitfield }.build()
        }
        assertEquals(true, senderAllowsMqtt(flagged(5, 1), node))
        assertEquals(true, senderAllowsMqtt(flagged(5, 0b11), node))
        assertEquals(false, senderAllowsMqtt(flagged(5, 0b10), node))
        assertEquals(false, senderAllowsMqtt(flagged(5, null), node))
        assertEquals(true, senderAllowsMqtt(flagged(node, null), node))
        val encrypted = packet { wb ->
            wb.from = 5
            wb.id = 7
            wb.encrypted = byteArrayOf(1, 2).toByteString()
        }
        assertNull(senderAllowsMqtt(encrypted, node))
    }

    @Test
    fun `proxy channel comes from the envelope then the topic`() {
        val packet = packet { wb ->
            wb.from = 5
            wb.id = 7
        }
        assertEquals(
            "Madrid",
            proxyChannelName(
                "msh/EU_868/2/e/LongFast/!1",
                ServiceEnvelope.Builder()
                    .also { wb ->
                        wb.packet = packet
                        wb.channel_id = "Madrid"
                        wb.gateway_id = "!1"
                    }
                    .build(),
            ),
        )
        assertEquals("LongFast", proxyChannelName("msh/EU_868/2/e/LongFast/!1", null))
        assertEquals("LongFast", proxyChannelName("msh/EU_868/2/json/LongFast/!1", null))
        assertNull(proxyChannelName("msh/EU_868/2/e/!1", null))
        assertNull(proxyChannelName("msh/EU_868/2/map/", null))
    }

    @Test
    fun `envelopes carry the gateway id and channel`() {
        val packet = packet { wb ->
            wb.from = 5
            wb.id = 7
        }
        val envelope = decodeEnvelope(buildEnvelope(packet, 0xAB, "LongFast"))
        assertEquals("!000000ab", envelope?.gateway_id)
        assertEquals("LongFast", envelope?.channel_id)
        assertEquals(7, envelope?.packet?.id)
        assertEquals("", decodeEnvelope(buildEnvelope(packet, 0xAB))?.channel_id)
    }

    @Test
    fun `recent keys expire and keep a hard cap`() {
        val keys = RecentKeys<Int>(windowMs = 1_000, capacity = 2)
        assertTrue(keys.noteIfNew(1, 0))
        assertFalse(keys.noteIfNew(1, 500))
        assertTrue(keys.contains(1, 1_000))
        assertFalse(keys.contains(1, 2_001))
        keys.note(1, 3_000)
        keys.note(2, 3_000)
        keys.note(3, 3_000)
        assertFalse(keys.contains(1, 3_000))
        assertTrue(keys.contains(2, 3_000) && keys.contains(3, 3_000))
    }
}
