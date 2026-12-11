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
@file:Suppress("MagicNumber")

package org.meshtastic.feature.node.jencore

import okio.ByteString
import okio.ByteString.Companion.decodeHex
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.common.util.formatString
import org.meshtastic.core.model.ReticulumPacket
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.model.meshCoreNodeTypeName
import org.meshtastic.core.model.meshCorePayloadName
import org.meshtastic.core.model.meshCoreRouteName
import org.meshtastic.proto.MeshPacket

/**
 * One line of a packet's field tree, named as the protocol names it. [offset] and [length] mark its bytes in the frame
 * for the hex dump; derived values have no offset. [warning] marks a check that failed, shown in red.
 */
data class PacketField(
    val name: String,
    val value: String,
    val offset: Int? = null,
    val length: Int = 0,
    val depth: Int = 0,
    val warning: Boolean = false,
)

/** The bytes the hex dump shows for [row]: the whole frame, or a Meshtastic packet's payload. */
fun JenCorePacketRow.frameBytes(): ByteString? = frameHex?.let { runCatching { it.decodeHex() }.getOrNull() }

/** Every field the app can name in [row], in frame order. */
fun packetFields(row: JenCorePacketRow): List<PacketField> = when (row.source) {
    PacketSource.MESHCORE -> row.frameBytes()?.let(::meshCoreFields).orEmpty() + decodedFields(row)
    PacketSource.RNODE -> row.reticulum?.let(::reticulumFields).orEmpty()
    PacketSource.MESHTASTIC -> row.meshtastic?.let { meshtasticFields(it, row) }.orEmpty()
    PacketSource.CONVERTED -> convertedFields(row)
} + receptionFields(row)

/** What the radio measured, the same for every protocol. An out-of-range SF/tier byte is red, never hidden. */
private fun receptionFields(row: JenCorePacketRow): List<PacketField> {
    val sfTier = RxSfTier.of(row.sfTier)
    return listOfNotNull(
        row.hopCount?.let { PacketField("hops_taken", "$it") },
        row.hashSize?.let { PacketField("hash_size", "$it B") },
        row.rssi?.let { PacketField("rssi", MetricFormatter.rssi(it)) },
        row.snr?.let { PacketField("snr", MetricFormatter.snr(it)) },
        row.frequencyError?.let { PacketField("frequency_error", MetricFormatter.frequencyError(it)) },
        row.codingRate?.let { PacketField("coding_rate", "4/${it + CODING_RATE_OFFSET}") },
        sfTier?.let { PacketField("sf_tier", it.compactLabel, warning = !it.isValid) },
    )
}

private const val CODING_RATE_OFFSET = 4

private fun hex(bytes: ByteString, from: Int, length: Int): String =
    bytes.substring(from, minOf(from + length, bytes.size)).hex()

private fun le32(bytes: ByteString, at: Int): Long =
    (0 until 4).fold(0L) { acc, i -> acc or ((bytes[at + i].toLong() and 0xFF) shl (8 * i)) }

@Suppress("LongMethod", "CyclomaticComplexMethod", "ReturnCount")
private fun meshCoreFields(frame: ByteString): List<PacketField> {
    if (frame.size < 2) return listOf(PacketField("frame", frame.hex(), 0, frame.size, warning = true))
    val fields = mutableListOf<PacketField>()
    val header = frame[0].toInt() and 0xFF
    val route = header and 0x03
    val type = (header shr 2) and 0x0F
    fields +=
        PacketField(
            "header",
            formatString(
                "0x%02X: %s, %s, v%d",
                header,
                meshCoreRouteName(route),
                meshCorePayloadName(type),
                header shr 6,
            ),
            0,
            1,
        )
    var at = 1
    if (route == 0 || route == 3) {
        if (frame.size < at + 4) return fields
        fields += PacketField("transport_codes", hex(frame, at, 4), at, 4)
        at += 4
    }
    if (at >= frame.size) return fields
    val pathLength = frame[at].toInt() and 0xFF
    val size = (pathLength shr 6) + 1
    val count = pathLength and 0x3F
    fields += PacketField("path_len", formatString("0x%02X: %d × %d B", pathLength, count, size), at, 1)
    at += 1
    if (count > 0 && at + count * size <= frame.size) {
        fields +=
            PacketField(
                "path",
                (0 until count).joinToString(" → ") { hex(frame, at + it * size, size) },
                at,
                count * size,
            )
    }
    at += count * size
    if (at > frame.size) return fields
    val payload = frame.size - at
    fun field(name: String, length: Int, value: String = hex(frame, at, length)) {
        if (at + length <= frame.size && length > 0) fields += PacketField(name, value, at, length, depth = 1)
        at += length
    }
    when (type) {
        0x04 -> {
            field("public_key", 32)
            if (at + 4 <= frame.size) field("timestamp", 4, "${le32(frame, at)}")
            field("signature", 64)
            if (at < frame.size) {
                val flags = frame[at].toInt() and 0xFF
                field("flags", 1, formatString("0x%02X: %s", flags, meshCoreNodeTypeName(flags and 0x0F)))
                if (flags and 0x10 != 0 && at + 8 <= frame.size) {
                    val lat = le32(frame, at).toInt() / 1e6
                    val lon = le32(frame, at + 4).toInt() / 1e6
                    field("location", 8, "${NumberFormatter.format(lat, 6)}, ${NumberFormatter.format(lon, 6)}")
                }
                if (flags and 0x20 != 0) field("feature_1", 2)
                if (flags and 0x40 != 0) field("feature_2", 2)
                if (flags and 0x80 != 0) field("name", frame.size - at, frame.substring(at).utf8())
            }
        }

        0x00,
        0x01,
        0x02,
        0x08,
        -> {
            field("dest_hash", 1)
            field("src_hash", 1)
            field("mac", 2)
            field("ciphertext", frame.size - at)
        }

        0x07 -> {
            field("dest_hash", 1)
            field("sender_public_key", 32)
            field("mac", 2)
            field("ciphertext", frame.size - at)
        }

        0x05,
        0x06,
        -> {
            field("channel_hash", 1)
            field("mac", 2)
            field("ciphertext", frame.size - at)
        }

        0x03 -> field("ack_crc", 4)

        else -> field("payload", payload)
    }
    return fields
}

private fun decodedFields(row: JenCorePacketRow): List<PacketField> = listOfNotNull(
    row.groupText?.let { PacketField("decrypted", "${it.channel} · ${it.sender ?: "?"}: ${it.text}") },
    row.regionName?.let { PacketField("region", it) },
)

@Suppress("LongMethod", "ReturnCount")
private fun reticulumFields(packet: ReticulumPacket): List<PacketField> {
    val fields = mutableListOf<PacketField>()
    fields +=
        PacketField(
            "flags",
            listOfNotNull(
                "IFAC".takeIf { packet.ifac },
                "HEADER_${packet.headerType + 1}",
                "context_flag".takeIf { packet.contextFlag },
                if (packet.transportType == 1) "TRANSPORT" else "BROADCAST",
                packet.destinationTypeName,
                packet.packetTypeName,
            )
                .joinToString(", "),
            0,
            1,
        )
    fields += PacketField("hops", "${packet.hops}", 1, 1)
    if (packet.ifac) return fields + PacketField("ifac_masked", packet.data.hex(), 2, packet.data.size, warning = true)
    var at = 2
    packet.transportId?.let {
        fields += PacketField("transport_id", it.hex(), at, it.size)
        at += it.size
    }
    packet.destinationHash?.let {
        fields += PacketField("destination", it.hex(), at, it.size)
        at += it.size
    }
    packet.contextName?.let {
        fields += PacketField("context", it, at, 1)
        at += 1
    }
    val announce = packet.announce
    if (announce == null) {
        if (packet.data.size > 0) fields += PacketField("data", packet.data.hex(), at, packet.data.size)
        return fields
    }
    fun part(name: String, bytes: ByteString?, value: String? = null) {
        bytes ?: return
        fields += PacketField(name, value ?: bytes.hex(), at, bytes.size, depth = 1)
        at += bytes.size
    }
    part("public_key", announce.publicKey)
    part("name_hash", announce.nameHash, listOfNotNull(announce.nameHash.hex(), announce.aspect).joinToString(" · "))
    part("random_hash", announce.randomHash, "${announce.randomHash.hex()} · ${announce.emittedSeconds}")
    part("ratchet", announce.ratchet)
    part("signature", announce.signature)
    part("app_data", announce.appData.takeIf { it.size > 0 }, announce.displayName ?: announce.appData.hex())
    fields += PacketField("identity_hash", announce.identityHash.hex())
    fields += PacketField("signature_valid", "${announce.signatureValid}", warning = !announce.signatureValid)
    fields += PacketField("destination_valid", "${announce.destinationValid}", warning = !announce.destinationValid)
    return fields
}

private fun meshtasticFields(packet: MeshPacket, row: JenCorePacketRow): List<PacketField> {
    val decoded = packet.decoded
    val payload = decoded?.payload ?: packet.encrypted ?: ByteString.EMPTY
    return listOfNotNull(
        PacketField("from", nodeHex(packet.from)),
        PacketField("to", nodeHex(packet.to)),
        PacketField("id", formatString("0x%08X", packet.id)),
        PacketField("channel", "${packet.channel}"),
        PacketField("hop_limit", "${packet.hop_limit}"),
        PacketField("hop_start", "${packet.hop_start}"),
        PacketField("want_ack", "${packet.want_ack}"),
        PacketField("via_mqtt", "${packet.via_mqtt}"),
        packet.relay_node.takeIf { it != 0 }?.let { PacketField("relay_node", formatString("0x%02X", it)) },
        packet.next_hop.takeIf { it != 0 }?.let { PacketField("next_hop", formatString("0x%02X", it)) },
        PacketField("priority", packet.priority.name),
        PacketField("portnum", decoded?.portnum?.name ?: "ENCRYPTED"),
        PacketField(if (decoded != null) "payload" else "encrypted", payload.hex(), 0, payload.size).takeIf {
            payload.size > 0
        },
        row.convertedText?.let { PacketField("text", it, depth = 1) },
    )
}

private fun convertedFields(row: JenCorePacketRow): List<PacketField> = listOfNotNull(
    row.payloadType?.let { PacketField("payload_type", meshCorePayloadName(it)) },
    row.routeType?.let { PacketField("route", meshCoreRouteName(it)) },
    row.hashSize?.let { PacketField("hash_size", "$it") },
    PacketField("path", row.path.joinToString(" → ")).takeIf { row.path.isNotEmpty() },
    row.relayNode?.let { PacketField("relay_node", formatString("0x%02X", it)) },
    row.convertedText?.let { PacketField("text", it) },
)
