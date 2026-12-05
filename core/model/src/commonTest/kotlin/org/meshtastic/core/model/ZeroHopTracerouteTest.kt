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
import org.meshtastic.proto.Data
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.RouteDiscovery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ZeroHopTracerouteTest {

    @Test
    fun `groups every neighbour reply under its broadcast request`() {
        val batches =
            buildZeroHopTracerouteBatches(
                logs =
                listOf(
                    broadcastRequest(id = 7, sentAt = 1_000),
                    reply(responder = A, requestId = 7, receivedAt = 1_900),
                    reply(responder = B, requestId = 7, receivedAt = 1_500),
                ),
                ourNodeNum = US,
            )

        assertEquals(1, batches.size)
        assertEquals(7, batches.single().requestId)
        assertEquals(1_000, batches.single().sentAtMillis)
        assertEquals(listOf(B, A), batches.single().replies.map { it.responderNodeNum })
        assertEquals(listOf(500L, 900L), batches.single().replies.map { it.roundTripMillis })
    }

    @Test
    fun `keeps one reply per responder`() {
        val batches =
            buildZeroHopTracerouteBatches(
                logs =
                listOf(
                    broadcastRequest(id = 7, sentAt = 1_000),
                    reply(responder = A, requestId = 7, receivedAt = 1_400),
                    reply(responder = A, requestId = 7, receivedAt = 1_900, uuid = "duplicate"),
                ),
                ourNodeNum = US,
            )

        assertEquals(1, batches.single().replies.size)
        assertEquals(1_400, batches.single().replies.single().receivedAtMillis)
    }

    @Test
    fun `matches replies without a request id inside the window`() {
        val batches =
            buildZeroHopTracerouteBatches(
                logs =
                listOf(
                    broadcastRequest(id = 7, sentAt = 1_000),
                    reply(responder = A, requestId = 0, receivedAt = 1_500),
                    reply(responder = B, requestId = 0, receivedAt = 1_000 + ZERO_HOP_REPLY_WINDOW_MILLIS + 1),
                ),
                ourNodeNum = US,
            )

        assertEquals(listOf(A), batches.single().replies.map { it.responderNodeNum })
    }

    @Test
    fun `does not match an id-less reply addressed to another node`() {
        val batches =
            buildZeroHopTracerouteBatches(
                logs =
                listOf(
                    broadcastRequest(id = 7, sentAt = 1_000),
                    reply(responder = A, requestId = 0, receivedAt = 1_500, to = OTHER),
                ),
                ourNodeNum = US,
            )

        assertTrue(batches.single().replies.isEmpty())
    }

    @Test
    fun `keeps replies to separate requests apart`() {
        val batches =
            buildZeroHopTracerouteBatches(
                logs =
                listOf(
                    broadcastRequest(id = 7, sentAt = 1_000),
                    broadcastRequest(id = 8, sentAt = 2_000),
                    reply(responder = A, requestId = 7, receivedAt = 1_500),
                    reply(responder = B, requestId = 8, receivedAt = 2_500),
                ),
                ourNodeNum = US,
            )

        assertEquals(listOf(8, 7), batches.map { it.requestId })
        assertEquals(listOf(B), batches[0].replies.map { it.responderNodeNum })
        assertEquals(listOf(A), batches[1].replies.map { it.responderNodeNum })
    }

    @Test
    fun `ignores direct traceroutes`() {
        val batches =
            buildZeroHopTracerouteBatches(
                logs =
                listOf(
                    directRequest(id = 7, sentAt = 1_000),
                    reply(responder = A, requestId = 7, receivedAt = 1_500),
                ),
                ourNodeNum = US,
            )

        assertTrue(batches.isEmpty())
    }

    @Test
    fun `keeps a broadcast request that has no replies yet`() {
        val batches = buildZeroHopTracerouteBatches(listOf(broadcastRequest(id = 7, sentAt = 1_000)), ourNodeNum = US)

        assertEquals(1, batches.size)
        assertTrue(batches.single().replies.isEmpty())
    }

    private fun broadcastRequest(id: Int, sentAt: Long) =
        requestLog(id = id, sentAt = sentAt, to = NodeAddress.NODENUM_BROADCAST)

    private fun directRequest(id: Int, sentAt: Long) = requestLog(id = id, sentAt = sentAt, to = A)

    private fun requestLog(id: Int, sentAt: Long, to: Int) = MeshLog(
        uuid = "request-$id",
        message_type = "Packet",
        received_date = sentAt,
        raw_message = "",
        fromNum = MeshLog.NODE_NUM_LOCAL,
        portNum = PortNum.TRACEROUTE_APP.value,
        fromRadio =
        FromRadio.Builder()
            .also { wb ->
                wb.packet =
                    MeshPacket.Builder()
                        .also { p ->
                            p.id = id
                            p.to = to
                            p.decoded =
                                Data.Builder()
                                    .also { d ->
                                        d.portnum = PortNum.TRACEROUTE_APP
                                        d.want_response = true
                                        d.dest = to
                                    }
                                    .build()
                        }
                        .build()
            }
            .build(),
    )

    private fun reply(
        responder: Int,
        requestId: Int,
        receivedAt: Long,
        to: Int = US,
        uuid: String = "reply-$responder-$receivedAt",
    ) = MeshLog(
        uuid = uuid,
        message_type = "Packet",
        received_date = receivedAt,
        raw_message = "",
        fromNum = responder,
        portNum = PortNum.TRACEROUTE_APP.value,
        rssi = -80,
        snr = 5.5f,
        frequencyError = -120f,
        codingRate = 3,
        fromRadio =
        FromRadio.Builder()
            .also { wb ->
                wb.packet =
                    MeshPacket.Builder()
                        .also { p ->
                            p.from = responder
                            p.to = to
                            p.decoded =
                                Data.Builder()
                                    .also { d ->
                                        d.portnum = PortNum.TRACEROUTE_APP
                                        d.request_id = requestId
                                        d.payload =
                                            RouteDiscovery.ADAPTER.encode(
                                                RouteDiscovery.Builder()
                                                    .also { rd -> rd.route = emptyList() }
                                                    .build(),
                                            )
                                                .toByteString()
                                    }
                                    .build()
                        }
                        .build()
            }
            .build(),
    )

    private companion object {
        const val US = 30
        const val A = 10
        const val B = 20
        const val OTHER = 40
    }
}
