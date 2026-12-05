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
package org.meshtastic.core.model.wardrive

import org.meshtastic.core.model.RxSfTier

/** A located estimate ready for export, labelled with the transmitter it belongs to. */
data class NamedEstimate(val source: WardriveSource, val estimate: LocationEstimate)

/** Builds the files a wardrive session can be saved as. Pure text, so it runs the same on every platform. */
object WardriveExport {
    private val CSV_COLUMNS =
        listOf(
            "time_ms",
            "fix",
            "latitude",
            "longitude",
            "altitude_m",
            "accuracy_m",
            "speed_mps",
            "bearing_deg",
            "fix_age_ms",
            "kind",
            "from",
            "to",
            "packet_id",
            "port",
            "channel",
            "encrypted",
            "relay_node",
            "hop_start",
            "hop_limit",
            "hops_away",
            "rssi_dbm",
            "snr_db",
            "frequency_error_hz",
            "coding_rate",
            "jc_route",
            "jc_payload",
            "jc_path",
            "jc_sender",
            "jc_name",
            "source",
            "remote_snr_db",
            "jc_path_hash_size",
            "rx_sf_tier",
            "sf",
            "tier",
        )

    private fun WardrivePacket.values(): List<Any?> = listOf(
        time,
        fixState.name.lowercase(),
        latitude,
        longitude,
        altitude,
        accuracy,
        speed,
        bearing,
        fixAgeMillis,
        kind.name.lowercase(),
        nodeId(fromNum),
        nodeId(toNum),
        packetId.toUInt(),
        portNum,
        channel,
        encrypted,
        relayNode,
        hopStart,
        hopLimit,
        hopsAway,
        rssi,
        snr,
        frequencyError,
        codingRate,
        jcRoute,
        jcPayload,
        jcPath,
        jcSender,
        jcName,
        source?.label,
        remoteSnr,
        jcPathHashSize,
        sfTier,
        // Decoded for reading the file by eye; rx_sf_tier is the raw byte and is what an import reads back.
        RxSfTier.of(sfTier)?.spreadingFactor,
        RxSfTier.of(sfTier)?.tier,
    )

    private fun nodeId(num: Int): String = "!" + num.toUInt().toString(HEX).padStart(NODE_ID_CHARS, '0')

    /** One row per packet, every column always present; an unknown value is an empty cell, never 0. */
    fun toCsv(packets: List<WardrivePacket>): String = buildString {
        append(CSV_COLUMNS.joinToString(",")).append('\n')
        for (packet in packets) {
            append(packet.values().joinToString(",") { csvCell(it) }).append('\n')
        }
    }

    private fun csvCell(value: Any?): String {
        val text = value?.toString() ?: return ""
        val needsQuotes = text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + text.replace("\"", "\"\"") + "\"" else text
    }

    /**
     * A GeoJSON FeatureCollection: one Point per located packet with the CSV columns as properties, then one Point per
     * estimate. Packets heard without a fix cannot be drawn and are only in the CSV.
     */
    fun toGeoJson(packets: List<WardrivePacket>, estimates: List<NamedEstimate> = emptyList()): String {
        val features = buildList {
            for (packet in packets) {
                val lat = packet.latitude
                val lon = packet.longitude
                if (lat != null && lon != null) {
                    val properties =
                        CSV_COLUMNS.zip(packet.values()).filter { it.second != null } + ("type" to "packet")
                    add(feature(lon, lat, properties))
                }
            }
            for (named in estimates) {
                val estimate = named.estimate
                add(
                    feature(
                        estimate.longitude,
                        estimate.latitude,
                        listOf(
                            "type" to "estimate",
                            "source" to named.source.label,
                            "radius_m" to estimate.radiusMeters,
                            "quality" to estimate.quality.name.lowercase(),
                            "samples" to estimate.samples,
                            "positions" to estimate.positions,
                            "path_loss_exponent" to estimate.pathLossExponent,
                        )
                            .filter { it.second != null },
                    ),
                )
            }
        }
        return "{\"type\":\"FeatureCollection\",\"features\":[" + features.joinToString(",") + "]}"
    }

    private fun feature(lon: Double, lat: Double, properties: List<Pair<String, Any?>>): String {
        val props = properties.joinToString(",") { (key, value) -> jsonString(key) + ":" + jsonValue(value) }
        return "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[$lon,$lat]}," +
            "\"properties\":{$props}}"
    }

    private fun jsonValue(value: Any?): String = when (value) {
        null -> "null"

        is Boolean,
        is Int,
        is Long,
        is UInt,
        -> value.toString()

        is Float -> if (value.isFinite()) value.toString() else "null"

        is Double -> if (value.isFinite()) value.toString() else "null"

        else -> jsonString(value.toString())
    }

    private fun jsonString(text: String): String = buildString {
        append('"')
        for (char in text) {
            when {
                char == '"' -> append("\\\"")
                char == '\\' -> append("\\\\")
                char == '\n' -> append("\\n")
                char == '\r' -> append("\\r")
                char == '\t' -> append("\\t")
                char < ' ' -> append("\\u").append(char.code.toString(HEX).padStart(UNICODE_DIGITS, '0'))
                else -> append(char)
            }
        }
        append('"')
    }

    private const val HEX = 16
    private const val NODE_ID_CHARS = 8
    private const val UNICODE_DIGITS = 4
}
