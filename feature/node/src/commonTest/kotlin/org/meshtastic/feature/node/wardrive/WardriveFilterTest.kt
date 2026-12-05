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
package org.meshtastic.feature.node.wardrive

import org.meshtastic.core.model.Node
import org.meshtastic.core.model.wardrive.EstimateQuality
import org.meshtastic.core.model.wardrive.LocationEstimate
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.model.wardrive.WardrivePacket
import org.meshtastic.core.model.wardrive.WardriveSource
import org.meshtastic.proto.Position
import org.meshtastic.proto.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WardriveFilterTest {
    private fun packet(
        kind: WardriveKind = WardriveKind.MESHTASTIC,
        hops: Int? = 0,
        from: Int = 0x101,
        relay: Int? = 0x01,
        rssi: Int? = -90,
        snr: Float? = 2f,
        frequencyError: Float? = null,
        jcRoute: Int? = null,
        jcPath: String? = null,
        time: Long = 0,
        sfTier: Int? = null,
    ) = WardrivePacket(
        sessionId = 1,
        time = time,
        latitude = 40.0,
        longitude = -3.0,
        fixAgeMillis = 100,
        kind = kind,
        fromNum = from,
        relayNode = relay,
        hopsAway = hops,
        rssi = rssi,
        snr = snr,
        frequencyError = frequencyError,
        jcRoute = jcRoute,
        jcPath = jcPath,
        sfTier = sfTier,
    )

    @Test
    fun `the SF and tier filter keeps only that detector`() {
        val main = packet(sfTier = 0x05)
        val side = packet(sfTier = 0x38)
        val unknown = packet(sfTier = null)
        val filter = WardriveFilter(sfTier = 0x38)

        assertEquals(listOf(side), listOf(main, side, unknown).filter(filter::matches))
        assertEquals(listOf(main, side, unknown), listOf(main, side, unknown).filter(WardriveFilter()::matches))
        assertEquals(listOf(0x05, 0x38), buildSessionView(listOf(side, main, unknown, side)).sfTiers)
    }

    private val direct = packet(hops = 0)
    private val relayed = packet(hops = 2)
    private val unknownHops = packet(hops = null)
    private val jcDirect = packet(kind = WardriveKind.JENCORE, hops = null, relay = null, jcRoute = 1, jcPath = "")
    private val jcRelayed = packet(kind = WardriveKind.JENCORE, hops = null, relay = null, jcRoute = 1, jcPath = "0a")
    private val rnode = packet(kind = WardriveKind.RNODE, hops = null, relay = null)
    private val all = listOf(direct, relayed, unknownHops, jcDirect, jcRelayed, rnode)

    private fun shown(filter: WardriveFilter) = buildSessionView(all).visiblePackets(filter)

    @Test
    fun `both shows everything including receptions whose hop count is unknown`() {
        assertEquals(all, shown(WardriveFilter()))
    }

    @Test
    fun `direct and relayed split on the hop count and the JenCore path`() {
        assertEquals(listOf(direct, jcDirect), shown(WardriveFilter(hops = HopFilter.DIRECT)))
        assertEquals(listOf(relayed, jcRelayed), shown(WardriveFilter(hops = HopFilter.RELAYED)))
    }

    @Test
    fun `protocol filter keeps one family`() {
        assertEquals(listOf(direct, relayed, unknownHops), shown(WardriveFilter(kind = WardriveKind.MESHTASTIC)))
        assertEquals(listOf(jcDirect, jcRelayed), shown(WardriveFilter(kind = WardriveKind.JENCORE)))
        assertEquals(listOf(rnode), shown(WardriveFilter(kind = WardriveKind.RNODE)))
    }

    @Test
    fun `the transmitter list follows the protocol and hop filters`() {
        val filter = WardriveFilter(kind = WardriveKind.MESHTASTIC, hops = HopFilter.RELAYED)

        assertEquals(true, filter.allows(WardriveSource.Relay(1)))
        assertEquals(false, filter.allows(WardriveSource.Node(1)))
        assertEquals(false, filter.allows(WardriveSource.JenCoreRelay("0a")))
    }

    @Test
    fun `snr colours step down and a missing reading is grey`() {
        assertEquals(SNR_STEPS[0].second, snrColor(8f))
        assertEquals(SNR_STEPS[2].second, snrColor(-3f))
        assertEquals(SNR_STEPS.last().second, snrColor(-20f))
        assertEquals(UNKNOWN_RSSI_COLOR, snrColor(null))
    }

    @Test
    fun `relay colouring gives the busiest transmitters their own colour`() {
        val view = buildSessionView(listOf(relayed, relayed, direct))
        val colors = view.relayColors()

        assertEquals(RELAY_PALETTE[0], colors[WardriveSource.Relay(1)])
        assertEquals(RELAY_PALETTE[0], pointColor(relayed, WardriveColorBy.RELAY, colors))
        assertEquals(UNKNOWN_RSSI_COLOR, pointColor(unknownHops.copy(relayNode = null), WardriveColorBy.RELAY, colors))
    }

    private fun node(num: Int, hops: Int = 1, lastHeard: Int = 0, lat: Double? = null, lon: Double? = null) = Node(
        num = num,
        user = User.Builder().also { it.long_name = "n$num" }.build(),
        hopsAway = hops,
        lastHeard = lastHeard,
        position =
        Position.Builder()
            .also { p ->
                p.latitude_i = lat?.let { (it * 1e7).toInt() }
                p.longitude_i = lon?.let { (it * 1e7).toInt() }
            }
            .build(),
    )

    @Test
    fun `relay candidates rank nodes heard directly in the session first`() {
        val nodes = listOf(node(0x201, hops = 0), node(0x301, hops = 3), node(0x402)).associateBy { it.num }
        val session = listOf(packet(hops = 0, from = 0x301))

        val ranked = relayCandidates(0x01, session, nodes, estimate = null).map { it.num }

        assertEquals(listOf(0x301, 0x201), ranked)
    }

    @Test
    fun `relay candidates then rank by distance from the estimate`() {
        val nodes =
            listOf(node(0x201, lat = 41.0, lon = -3.0), node(0x301, lat = 40.001, lon = -3.0)).associateBy { it.num }
        val estimate =
            LocationEstimate(
                latitude = 40.0,
                longitude = -3.0,
                radiusMeters = 100.0,
                pathLossExponent = 2.5,
                samples = 10,
                positions = 10,
                quality = EstimateQuality.GOOD,
            )

        val ranked = relayCandidates(0x01, emptyList(), nodes, estimate).map { it.num }

        assertEquals(listOf(0x301, 0x201), ranked)
    }

    @Test
    fun `relay candidates stop at five`() {
        val nodes = (1..8).map { node((it shl 8) or 0x01) }.associateBy { it.num }

        assertEquals(MAX_CANDIDATES, relayCandidates(0x01, emptyList(), nodes, null).size)
    }

    @Test
    fun `metric series counts receptions without a reading and drops a zero rssi`() {
        val series =
            metricSeries(
                listOf(packet(rssi = -80, time = 2), packet(rssi = 0, time = 1), packet(rssi = null, time = 3)),
                WardriveMetric.RSSI,
            )

        assertEquals(listOf(-80.0), series.points.map { it.value })
        assertEquals(2, series.missing)
        assertEquals(-80.0, series.average)
    }

    @Test
    fun `metric series is oldest first`() {
        val series =
            metricSeries(
                listOf(packet(frequencyError = 5f, time = 9), packet(frequencyError = -5f, time = 1)),
                WardriveMetric.FREQUENCY_ERROR,
            )

        assertEquals(listOf(1L, 9L), series.points.map { it.time })
        assertNull(metricSeries(emptyList(), WardriveMetric.SNR).min)
    }
}
