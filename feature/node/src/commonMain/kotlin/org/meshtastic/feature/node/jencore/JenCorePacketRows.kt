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
import org.meshtastic.core.model.decodeMeshCoreGroupText
import org.meshtastic.core.model.detectRegion
import org.meshtastic.core.model.jenCoreMetadata
import org.meshtastic.core.model.meshCorePayloadName
import org.meshtastic.proto.PortNum

/** Where a row of the packet log came from. */
enum class PacketSource {
    /** A MeshCore packet the firmware turned into a Meshtastic one; only its metadata reaches the app. */
    CONVERTED,

    /** A complete MeshCore frame from the raw tunnel. */
    MESHCORE,

    /** A complete RNode/Reticulum frame from the raw tunnel. */
    RNODE,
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
) {
    /** A flood packet collects the repeaters it passed; a direct one lists the hops it still has to take. */
    val isFlood: Boolean
        get() = routeType == ROUTE_TRANSPORT_FLOOD || routeType == ROUTE_FLOOD

    /** The repeater we heard a flood packet from, or null when it came straight from its sender. */
    val lastRepeater: String?
        get() = if (isFlood) path.lastOrNull() else null

    /** Whoever wrote the packet, as far as the app can tell: a channel message's sender or an advert's name. */
    val senderName: String?
        get() = groupText?.sender ?: nodeName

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

/**
 * [channels] are the group channels tried on a `GRP_TXT`: the known ones plus the radio's JC channels. [regions] are
 * the regions a scoped flood is checked against: the known ones plus those the user saved.
 */
fun RawTunnelPacket.toPacketRow(
    channels: List<MeshCoreChannel> = MESHCORE_KNOWN_CHANNELS,
    regions: List<MeshCoreRegion> = MESHCORE_KNOWN_REGIONS,
): JenCorePacketRow {
    val info = meshCore
    return JenCorePacketRow(
        key = "raw:$uuid",
        time = receivedDate,
        source = if (kind == RawTunnelKind.RNODE) PacketSource.RNODE else PacketSource.MESHCORE,
        payloadType = info?.payloadType,
        routeType = info?.routeType,
        hashSize = info?.pathHashSize,
        path = info?.pathHashes.orEmpty().map { it.hex() },
        senderHash = info?.senderHash?.hex(),
        destinationHash = info?.destinationHash?.hex(),
        channelHash = info?.channelHash,
        nodeName = info?.nodeName,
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
) {
    val isActive: Boolean
        get() = text.isNotBlank() || types.isNotEmpty() || sources.isNotEmpty() || decodedOnly
}

private fun JenCorePacketRow.searchText(names: MeshCoreHashNames): Sequence<String?> {
    val hashes = path + listOfNotNull(senderHash, destinationHash)
    return sequenceOf(
        payloadType?.let(::meshCorePayloadName),
        nodeName,
        groupText?.channel,
        regionName,
        groupText?.sender,
        groupText?.text,
        convertedText,
    ) + hashes.asSequence() + hashes.asSequence().map(names::nameOf)
}

private fun JenCorePacketRow.matches(filter: PacketFilter, names: MeshCoreHashNames): Boolean {
    val needle = filter.text.trim()
    return (filter.types.isEmpty() || payloadType in filter.types) &&
        (filter.sources.isEmpty() || source in filter.sources) &&
        (!filter.decodedOnly || isDecoded) &&
        (needle.isEmpty() || searchText(names).any { it?.contains(needle, ignoreCase = true) == true })
}

/** The rows [filter] lets through, in their original order. */
fun List<JenCorePacketRow>.filteredBy(filter: PacketFilter, names: MeshCoreHashNames): List<JenCorePacketRow> =
    if (filter.isActive) filter { it.matches(filter, names) } else this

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
