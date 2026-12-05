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

import org.meshtastic.core.model.util.snrOrNull
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum
import org.meshtastic.proto.RouteDiscovery

/** One direct neighbour's answer to a zero-hop broadcast traceroute. */
data class ZeroHopTracerouteReply(
    val responderNodeNum: Int,
    val logUuid: String,
    val receivedAtMillis: Long,
    /** Time between the broadcast request and this reply, in milliseconds. */
    val roundTripMillis: Long,
    val route: RouteDiscovery?,
    val rssi: Int?,
    val snr: Float?,
    val frequencyError: Float?,
    val codingRate: Int?,
    /**
     * Raw Nexus `rx_sf_tier` (tag 68): spreading factor and TIER detector, see [org.meshtastic.core.model.RxSfTier].
     */
    val sfTier: Int? = null,
)

/** One zero-hop broadcast request and the direct neighbours that answered it. */
data class ZeroHopTracerouteBatch(
    val requestId: Int,
    val sentAtMillis: Long,
    val replies: List<ZeroHopTracerouteReply>,
)

/**
 * Groups traceroute logs into zero-hop broadcast batches.
 *
 * A reply is matched to its request by `decoded.request_id`. Firmware that does not echo the id sends `0`; those
 * replies are matched to the most recent broadcast request received within [ZERO_HOP_REPLY_WINDOW_MILLIS], provided
 * they are addressed to us. Replies are deduplicated per responder (the first one wins) and batches are returned newest
 * first.
 */
fun buildZeroHopTracerouteBatches(logs: List<MeshLog>, ourNodeNum: Int?): List<ZeroHopTracerouteBatch> {
    val traceroutes =
        logs
            .asSequence()
            .filter { it.portNum == PortNum.TRACEROUTE_APP.value }
            .mapNotNull { log -> log.meshPacket?.let { log to it } }
            .toList()

    val requests =
        traceroutes
            .filter { (log, packet) ->
                log.fromNum == MeshLog.NODE_NUM_LOCAL &&
                    packet.id != 0 &&
                    packet.to == NodeAddress.NODENUM_BROADCAST &&
                    packet.decoded?.want_response == true
            }
            .sortedBy { (log, _) -> log.received_date }

    if (requests.isEmpty()) return emptyList()

    val repliesByRequest = mutableMapOf<Int, MutableMap<Int, ZeroHopTracerouteReply>>()

    val replies =
        traceroutes
            .filter { (log, packet) ->
                log.fromNum != MeshLog.NODE_NUM_LOCAL &&
                    packet.decoded?.want_response != true &&
                    packet.fullRouteDiscovery != null
            }
            .sortedBy { (log, _) -> log.received_date }

    for ((log, packet) in replies) {
        val request = findRequest(packet, log.received_date, requests, ourNodeNum) ?: continue
        val requestId = request.meshPacket?.id
        if (requestId != null) {
            val reply =
                ZeroHopTracerouteReply(
                    responderNodeNum = log.fromNum,
                    logUuid = log.uuid,
                    receivedAtMillis = log.received_date,
                    roundTripMillis = (log.received_date - request.received_date).coerceAtLeast(0),
                    route = packet.fullRouteDiscovery,
                    rssi = log.rssi ?: packet.rx_rssi,
                    snr = log.snr ?: packet.snrOrNull(),
                    frequencyError = log.frequencyError,
                    codingRate = log.codingRate,
                    sfTier = log.sfTier,
                )
            val repliesForRequest = repliesByRequest.getOrPut(requestId) { mutableMapOf() }
            if (log.fromNum !in repliesForRequest) repliesForRequest[log.fromNum] = reply
        }
    }

    return requests
        .map { (requestLog, requestPacket) ->
            ZeroHopTracerouteBatch(
                requestId = requestPacket.id,
                sentAtMillis = requestLog.received_date,
                replies = repliesByRequest[requestPacket.id]?.values?.sortedBy { it.receivedAtMillis }.orEmpty(),
            )
        }
        .reversed()
}

private fun findRequest(
    reply: MeshPacket,
    receivedAtMillis: Long,
    requests: List<Pair<MeshLog, MeshPacket>>,
    ourNodeNum: Int?,
): MeshLog? {
    val requestId = reply.decoded?.request_id ?: 0
    return if (requestId != 0) {
        requests.lastOrNull { (log, packet) -> packet.id == requestId && receivedAtMillis >= log.received_date }?.first
    } else if (ourNodeNum == null || reply.to != ourNodeNum) {
        // Firmware that does not echo the request id: only a reply addressed to us can belong to the broadcast.
        null
    } else {
        requests
            .lastOrNull { (log, _) ->
                receivedAtMillis >= log.received_date &&
                    receivedAtMillis - log.received_date <= ZERO_HOP_REPLY_WINDOW_MILLIS
            }
            ?.first
    }
}

/** Replies without an echoed request id are matched to a broadcast received within this window. */
const val ZERO_HOP_REPLY_WINDOW_MILLIS: Long = 60_000
