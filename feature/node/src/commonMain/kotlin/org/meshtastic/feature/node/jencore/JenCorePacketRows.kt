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
package org.meshtastic.feature.node.jencore

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.model.MESHCORE_KNOWN_CHANNELS
import org.meshtastic.core.model.MESHCORE_KNOWN_REGIONS
import org.meshtastic.core.model.MeshCoreChannel
import org.meshtastic.core.model.MeshCoreGroupText
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.MeshCoreRegion
import org.meshtastic.core.model.MeshLog
import org.meshtastic.core.model.RawTunnelKind
import org.meshtastic.core.model.RawTunnelPacket
import org.meshtastic.core.model.ReticulumPacket
import org.meshtastic.core.model.decodeMeshCoreGroupText
import org.meshtastic.core.model.detectRegion
import org.meshtastic.core.model.jenCoreMetadata
import org.meshtastic.core.model.meshCorePayloadName
import org.meshtastic.core.model.parseReticulumPacket
import org.meshtastic.proto.MeshPacket
import org.meshtastic.proto.PortNum

/** Where a row of the packet log came from. */
enum class PacketSource {
    /** A MeshCore packet the firmware turned into a Meshtastic one; only its metadata reaches the app. */
    CONVERTED,

    /** A complete MeshCore frame from the raw tunnel. */
    MESHCORE,

    /** A complete RNode/Reticulum frame from the raw tunnel. */
    RNODE,

    /** An ordinary Meshtastic packet from the packet log. */
    MESHTASTIC,
}

/** The protocol switch above the packet list; MeshCore covers both converted and raw MeshCore packets. */
enum class PacketProtocol {
    ALL,
    MESHTASTIC,
    MESHCORE,
    RNODE,
    ;

    fun includes(source: PacketSource): Boolean = when (this) {
        ALL -> true
        MESHTASTIC -> source == PacketSource.MESHTASTIC
        MESHCORE -> source == PacketSource.MESHCORE || source == PacketSource.CONVERTED
        RNODE -> source == PacketSource.RNODE
    }
}

/** One packet of the log, with everything the list, the filters and the stats need already worked out. */
data class JenCorePacketRow(
    val key: String,
    val time: Long,
    val source: PacketSource,
    /** MeshCore payload type, see [meshCorePayloadName]; null for an RNode frame. */
    val payloadType: Int? = null,
    /** MeshCore route type 0-3; null for an RNode frame. */
    val routeType: Int? = null,
    /** Bytes per path hash: 1, 2 or 3. */
    val hashSize: Int? = null,
    /** Path hashes in hex, oldest hop first. */
    val path: List<String> = emptyList(),
    /** True when the firmware dropped older hops, so [path] is only the tail. */
    val pathTruncated: Boolean = false,
    val senderHash: String? = null,
    val destinationHash: String? = null,
    val channelHash: Int? = null,
    /** Name from an ADVERT. */
    val nodeName: String? = null,
    val nodeType: Int? = null,
    /** A channel message the app could decrypt itself. */
    val groupText: MeshCoreGroupText? = null,
    /** Text of a converted packet, which the firmware already decrypted. */
    val convertedText: String? = null,
    val relayNode: Int? = null,
    val regionIndex: Int? = null,
    /** The region a known transport code names, such as `#es`; null when the frame has none or it is unknown. */
    val regionName: String? = null,
    val rssi: Int? = null,
    val snr: Float? = null,
    val frequencyError: Float? = null,
    val codingRate: Int? = null,
    val sfTier: Int? = null,
    /** The whole frame in hex; null for a converted packet, whose frame never reaches the app. */
    val frameHex: String? = null,
    val frameSize: Int? = null,
    /** Type shown for RNode and Meshtastic rows (packet type, port); MeshCore rows use [payloadType]. */
    val typeName: String? = null,
    /** Hops travelled, for rows that say it directly (Meshtastic hop start minus limit, Reticulum hops). */
    val hops: Int? = null,
    val fromNode: Int? = null,
    val toNode: Int? = null,
    val meshtastic: MeshPacket? = null,
    val reticulum: ReticulumPacket? = null,
) {
    /** The type label of any row: MeshCore payload type, Reticulum packet type or Meshtastic port. */
    val typeLabel: String?
        get() = typeName ?: payloadType?.let(::meshCorePayloadName)

    /** Hops the packet took, as far as the row tells. */
    val hopCount: Int?
        get() = hops ?: if (source != PacketSource.MESHTASTIC && isFlood) path.size else null

    /** A flood packet collects the repeaters it passed; a direct one lists the hops it still has to take. */
    val isFlood: Boolean
        get() = routeType == ROUTE_TRANSPORT_FLOOD || routeType == ROUTE_FLOOD

    /** The repeater we heard a flood packet from, or null when it came straight from its sender. */
    val lastRepeater: String?
        get() = if (isFlood) path.lastOrNull() else null

    /** Whoever wrote the packet, as far as the app can tell: a channel message's sender or an advert's name. */
    val senderName: String?
        get() = groupText?.sender ?: nodeName ?: reticulum?.announce?.displayName

    val isDecoded: Boolean
        get() = groupText != null || convertedText != null
}

fun MeshLog.toPacketRow(): JenCorePacketRow {
    val meta = jenCoreFlags?.let { jenCoreMetadata(it, jenCoreRelayNode, jenCorePath?.decodeHex()) }
    val decoded = meshPacket?.decoded
    return JenCorePacketRow(
        key = "converted:$uuid",
        time = received_date,
        source = PacketSource.CONVERTED,
        payloadType = meta?.payloadCode,
        routeType = meta?.routeType?.ordinal,
        hashSize = meta?.hashSize,
        path = meta?.hashes().orEmpty().map { it.hex() },
        pathTruncated = meta?.pathTruncated == true,
        convertedText = decoded?.takeIf { it.portnum == PortNum.TEXT_MESSAGE_APP }?.payload?.utf8(),
        relayNode = meta?.relayNode?.takeIf { it != 0 },
        regionIndex = meta?.regionIndex,
        rssi = rssi,
        snr = snr,
        frequencyError = frequencyError,
        codingRate = codingRate,
        sfTier = sfTier,
    )
}

/** An ordinary Meshtastic packet from the packet log; null for log rows that hold no packet. */
fun MeshLog.toMeshtasticRow(): JenCorePacketRow? {
    val packet = meshPacket ?: return null
    val decoded = packet.decoded
    val body = decoded?.payload ?: packet.encrypted ?: ByteString.EMPTY
    return JenCorePacketRow(
        key = "mt:$uuid",
        time = received_date,
        source = PacketSource.MESHTASTIC,
        typeName = decoded?.portnum?.name ?: ENCRYPTED,
        convertedText = decoded?.takeIf { it.portnum == PortNum.TEXT_MESSAGE_APP }?.payload?.utf8(),
        hops = (packet.hop_start - packet.hop_limit).takeIf { packet.hop_start > 0 && it >= 0 },
        fromNode = packet.from,
        toNode = packet.to,
        channelHash = packet.channel,
        relayNode = packet.relay_node.takeIf { it != 0 },
        rssi = rssi,
        snr = snr,
        frequencyError = frequencyError,
        codingRate = codingRate,
        sfTier = sfTier,
        frameHex = body.hex().takeIf { body.size > 0 },
        frameSize = body.size,
        meshtastic = packet,
    )
}

private const val ENCRYPTED = "ENCRYPTED"

/**
 * [channels] are the group channels tried on a `GRP_TXT`: the known ones plus the radio's JC channels. [regions] are
 * the regions a scoped flood is checked against: the known ones plus those the user saved.
 */
fun RawTunnelPacket.toPacketRow(
    channels: List<MeshCoreChannel> = MESHCORE_KNOWN_CHANNELS,
    regions: List<MeshCoreRegion> = MESHCORE_KNOWN_REGIONS,
): JenCorePacketRow {
    val info = meshCore
    val reticulum = if (kind == RawTunnelKind.RNODE) parseReticulumPacket(frame) else null
    return JenCorePacketRow(
        key = "raw:$uuid",
        time = receivedDate,
        source = if (kind == RawTunnelKind.RNODE) PacketSource.RNODE else PacketSource.MESHCORE,
        typeName = reticulum?.packetTypeName,
        hops = reticulum?.hops,
        reticulum = reticulum,
        payloadType = info?.payloadType,
        routeType = info?.routeType,
        hashSize = info?.pathHashSize,
        path = info?.pathHashes.orEmpty().map { it.hex() },
        senderHash = info?.senderHash?.hex(),
        destinationHash = info?.destinationHash?.hex() ?: reticulum?.destinationHash?.hex(),
        channelHash = info?.channelHash,
        nodeName = info?.nodeName ?: reticulum?.announce?.displayName,
        nodeType = info?.nodeType,
        groupText =
        info?.takeIf { it.payloadType == PAYLOAD_GRP_TXT }?.let { decodeMeshCoreGroupText(it.payload, channels) },
        regionName = info?.detectRegion(regions)?.name,
        rssi = rssi,
        snr = snr,
        frequencyError = frequencyError,
        codingRate = codingRate,
        sfTier = sfTier,
        frameHex = frame.hex(),
        frameSize = frame.size,
    )
}

/** What the packet list is narrowed to. Empty sets mean "everything". */
data class PacketFilter(
    val text: String = "",
    val types: Set<Int> = emptySet(),
    val sources: Set<PacketSource> = emptySet(),
    val decodedOnly: Boolean = false,
    val protocol: PacketProtocol = PacketProtocol.ALL,
    /** Type labels (see [JenCorePacketRow.typeLabel]) to keep. */
    val typeNames: Set<String> = emptySet(),
    /** Weakest RSSI kept, in dBm; rows without an RSSI are dropped while it is set. */
    val minRssi: Int? = null,
    /** Only rows from the last this many milliseconds. */
    val windowMillis: Long? = null,
) {
    val isActive: Boolean
        get() =
            text.isNotBlank() ||
                types.isNotEmpty() ||
                sources.isNotEmpty() ||
                decodedOnly ||
                protocol != PacketProtocol.ALL ||
                typeNames.isNotEmpty() ||
                minRssi != null ||
                windowMillis != null
}

private fun JenCorePacketRow.searchText(names: MeshCoreHashNames): Sequence<String?> {
    val hashes = path + listOfNotNull(senderHash, destinationHash)
    return sequenceOf(
        typeLabel,
        nodeName,
        fromNode?.let(::nodeHex),
        toNode?.let(::nodeHex),
        groupText?.channel,
        regionName,
        groupText?.sender,
        groupText?.text,
        convertedText,
    ) + hashes.asSequence() + hashes.asSequence().map(names::nameOf)
}

private fun JenCorePacketRow.matches(filter: PacketFilter, names: MeshCoreHashNames, now: Long): Boolean {
    val needle = filter.text.trim()
    val minRssi = filter.minRssi
    val window = filter.windowMillis
    return filter.protocol.includes(source) &&
        (filter.types.isEmpty() || payloadType in filter.types) &&
        (filter.typeNames.isEmpty() || typeLabel in filter.typeNames) &&
        (filter.sources.isEmpty() || source in filter.sources) &&
        (!filter.decodedOnly || isDecoded) &&
        (minRssi == null || (rssi ?: Int.MIN_VALUE) >= minRssi) &&
        (window == null || now - time <= window) &&
        (needle.isEmpty() || searchText(names).any { it?.contains(needle, ignoreCase = true) == true })
}

/** The rows [filter] lets through, in their original order; [now] anchors the time window. */
fun List<JenCorePacketRow>.filteredBy(
    filter: PacketFilter,
    names: MeshCoreHashNames,
    now: Long = 0,
): List<JenCorePacketRow> = if (filter.isActive) filter { it.matches(filter, names, now) } else this

/** Type labels present in [this] with their counts, most frequent first. */
fun List<JenCorePacketRow>.typeLabelCounts(): List<Pair<String, Int>> = mapNotNull {
    it.typeLabel
}
    .groupingBy { it }
    .eachCount()
    .toList()
    .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

/** A Meshtastic node number as `!1a2b3c4d`; broadcast reads `^all`. */
fun nodeHex(num: Int): String =
    if (num == BROADCAST) "^all" else "!" + num.toUInt().toString(HEX).padStart(NODE_HEX_DIGITS, '0')

private const val BROADCAST = -1
private const val HEX = 16
private const val NODE_HEX_DIGITS = 8

/** Payload types present in the log with how many packets each has, most frequent first. */
fun List<JenCorePacketRow>.payloadTypeCounts(): List<Pair<Int, Int>> = mapNotNull {
    it.payloadType
}
    .groupingBy { it }
    .eachCount()
    .toList()
    .sortedWith(compareByDescending<Pair<Int, Int>> { it.second }.thenBy { it.first })

internal const val ROUTE_TRANSPORT_FLOOD = 0
internal const val ROUTE_FLOOD = 1
internal const val PAYLOAD_TXT_MSG = 0x02
internal const val PAYLOAD_ADVERT = 0x04
internal const val PAYLOAD_GRP_TXT = 0x05
