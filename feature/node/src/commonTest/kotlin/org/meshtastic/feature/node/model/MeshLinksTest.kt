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

import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.proto.Data
import org.meshtastic.proto.FromRadio
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.Neighbor
import org.meshtastic.proto.NeighborInfo
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.RouteDiscovery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeshLinksTest {
    private val us = 100

    private fun log(packet: MeshPacket, time: Long = 5000) = MeshLog(
        uuid = "u",
        message_type = "Packet",
        received_date = time,
        raw_message = "",
        fromRadio = FromRadio.Builder().also { it.packet = packet }.build(),
    )

    private fun route(
        route: List<Int> = emptyList(),
        towards: List<Int> = emptyList(),
        back: List<Int> = emptyList(),
        snrBack: List<Int> = emptyList(),
    ) = RouteDiscovery.Builder()
        .also {
            it.route = route
            it.snr_towards = towards
            it.route_back = back
            it.snr_back = snrBack
        }
        .build()

    private fun traceroute(from: Int, to: Int, route: RouteDiscovery, request: Boolean) = MeshPacket.Builder()
        .also { packet ->
            packet.from = from
            packet.to = to
            packet.hop_start = 3
            packet.decoded =
                Data.Builder()
                    .also {
                        it.portnum = PortNum.TRACEROUTE_APP
                        it.payload = RouteDiscovery.ADAPTER.encodeByteString(route)
                        it.want_response = request
                    }
                    .build()
        }
        .build()

    @Test
    fun `a hop gets its SNR only when there is one figure per hop`() {
        val readings = routeLinkReadings(listOf(1, 2, 3), listOf(20, -128), time = 9)
        assertEquals(listOf(1 to 2, 2 to 3), readings.map { it.from to it.to })
        assertEquals(listOf(5f, null), readings.map { it.snr })
        // One figure short: nothing says which hop it belongs to.
        assertEquals(listOf(null, null), routeLinkReadings(listOf(1, 2, 3), listOf(20), time = 9).map { it.snr })
    }

    @Test
    fun `hops next to an unnamed relay are not links`() {
        val readings = routeLinkReadings(listOf(1, NodeAddress.NODENUM_BROADCAST, 3, 4), listOf(4, 4, 8), time = 9)
        assertEquals(listOf(3 to 4), readings.map { it.from to it.to })
        assertEquals(2f, readings.single().snr)
    }

    @Test
    fun `a reply addressed to us gives both paths`() {
        // We (100) traced node 30 through relay 20; the reply comes from 30 to us.
        val route = route(listOf(20), listOf(40, 20), listOf(20), listOf(12, -8))
        val readings = log(traceroute(from = 30, to = us, route = route, request = false)).linkReadings(us)
        assertEquals(
            listOf(Triple(us, 20, 10f), Triple(20, 30, 5f), Triple(30, 20, 3f), Triple(20, us, -2f)),
            readings.map { Triple(it.from, it.to, it.snr) },
        )
    }

    @Test
    fun `a reply overheard on its way gives only the forward path`() {
        val route = route(listOf(20), listOf(40, 20), emptyList(), listOf(12))
        val readings = log(traceroute(from = 30, to = 77, route = route, request = false)).linkReadings(us)
        assertEquals(listOf(77 to 20, 20 to 30), readings.map { it.from to it.to })
    }

    @Test
    fun `a request counts only when it was addressed to us`() {
        val route = route(listOf(20), listOf(40, 16))
        val toUs = log(traceroute(from = 30, to = us, route = route, request = true)).linkReadings(us)
        assertEquals(listOf(Triple(30, 20, 10f), Triple(20, us, 4f)), toUs.map { Triple(it.from, it.to, it.snr) })
        assertTrue(log(traceroute(from = 30, to = 77, route = route, request = true)).linkReadings(us).isEmpty())
    }

    @Test
    fun `a neighbour report says how the reporter heard each neighbour`() {
        fun neighbour(id: Int, snr: Float) = Neighbor.Builder()
            .also {
                it.node_id = id
                it.snr = snr
            }
            .build()
        val report =
            NeighborInfo.Builder()
                .also {
                    it.node_id = 50
                    it.neighbors = listOf(neighbour(51, 6.5f), neighbour(52, 0f))
                }
                .build()
        val packet =
            MeshPacket.Builder()
                .also { packet ->
                    packet.from = 50
                    packet.to = NodeAddress.NODENUM_BROADCAST
                    packet.decoded =
                        Data.Builder()
                            .also {
                                it.portnum = PortNum.NEIGHBORINFO_APP
                                it.payload = NeighborInfo.ADAPTER.encodeByteString(report)
                            }
                            .build()
                }
                .build()
        val readings = log(packet).linkReadings(us)
        assertEquals(
            listOf(Triple(51, 50, 6.5f), Triple(52, 50, null)),
            readings.map { Triple(it.from, it.to, it.snr) },
        )
        assertTrue(readings.all { it.source == LinkSource.NEIGHBOR_INFO })
    }

    @Test
    fun `links keep the two directions apart`() {
        val readings =
            listOf(
                LinkReading(1, 2, 4f, 100, LinkSource.TRACEROUTE),
                LinkReading(1, 2, 8f, 200, LinkSource.TRACEROUTE),
                LinkReading(1, 2, null, 300, LinkSource.TRACEROUTE),
                LinkReading(2, 1, -3f, 150, LinkSource.NEIGHBOR_INFO),
                LinkReading(3, 2, null, 50, LinkSource.TRACEROUTE),
            )
        val links = buildMeshLinks(readings)
        assertEquals(listOf(1 to 2, 2 to 3), links.map { it.a to it.b })
        val first = links.first()
        val forward = assertNotNull(first.aToB)
        assertEquals(3, forward.count)
        assertEquals(6f, forward.averageSnr)
        // The newest reading had no figure; the newest that had one is shown.
        assertEquals(8f, forward.lastSnr)
        assertEquals(300, forward.lastTime)
        assertEquals(-3f, first.bToA?.lastSnr)
        assertEquals(-3f, first.weakestSnr)
        assertEquals(setOf(LinkSource.TRACEROUTE, LinkSource.NEIGHBOR_INFO), first.sources)
        val second = links.last()
        assertNull(second.aToB)
        assertNull(second.weakestSnr)
    }

    @Test
    fun `a node sees each link from its own side`() {
        val links =
            buildMeshLinks(
                listOf(
                    LinkReading(1, 2, 4f, 100, LinkSource.TRACEROUTE),
                    LinkReading(3, 2, 7f, 200, LinkSource.TRACEROUTE),
                ),
            )
        val two = links.through(2)
        assertEquals(listOf(3, 1), two.map { it.other })
        assertEquals(7f, two.first().heardHere?.lastSnr)
        assertNull(two.first().heardThere)
        val one = links.through(1).single()
        assertEquals(2, one.other)
        assertEquals(4f, one.heardThere?.lastSnr)
        assertNull(one.heardHere)
    }

    @Test
    fun `the layout puts the centre in the middle and every node inside the frame`() {
        val readings =
            listOf(1 to 2, 1 to 3, 3 to 4, 8 to 9).map {
                LinkReading(it.first, it.second, null, 1, LinkSource.TRACEROUTE)
            }
        val links = buildMeshLinks(readings)
        val points = layoutMeshGraph(links, centre = 1)
        assertEquals(setOf(1, 2, 3, 4, 8, 9), points.keys)
        assertEquals(GraphPoint(0.5f, 0.5f), points[1])
        assertTrue(points.values.all { it.x in 0f..1f && it.y in 0f..1f })
        assertEquals(points.size, points.values.toSet().size)
        // Same input, same picture.
        assertEquals(points, layoutMeshGraph(links, centre = 1))
        // A centre that has no links falls back to the best-connected node.
        assertEquals(GraphPoint(0.5f, 0.5f), layoutMeshGraph(links, centre = 99)[1])
    }
}
