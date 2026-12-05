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

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * What a GeoJSON file gave: the packets read, and how many features were left out and why. [packets] carry session id
 * 0; whoever stores them assigns the real one.
 */
data class WardriveImportResult(
    val packets: List<WardrivePacket>,
    /** Estimate points: derived from the packets on export, so they are worked out again rather than stored. */
    val estimates: Int = 0,
    /** Features that are not a packet this app wrote: no time, no point, or an unknown shape. */
    val skipped: Int = 0,
)

/**
 * Reads back the GeoJSON [WardriveExport.toGeoJson] writes.
 *
 * The file never held everything: packets heard without a position are only in the CSV, and the session's name and its
 * start and end are not in it at all. Files written before the `remote_snr_db`, `jc_path_hash_size` and `rx_sf_tier`
 * properties existed simply lack them.
 */
object WardriveImport {
    private const val HEX = 16
    private const val FRESH_FIX_MS = 0L
    private val json = Json { ignoreUnknownKeys = true }

    /** The packets in [text], or null when it is not a GeoJSON feature collection at all. */
    fun fromGeoJson(text: String): WardriveImportResult? {
        val root =
            try {
                json.parseToJsonElement(text) as? JsonObject
            } catch (_: SerializationException) {
                null
            }
        val features = root?.get("features") as? JsonArray
        if (root?.string("type") != "FeatureCollection" || features == null) return null
        var estimates = 0
        var skipped = 0
        val packets = features.mapNotNull { element ->
            val feature = element as? JsonObject
            val properties = feature?.get("properties") as? JsonObject
            when {
                properties?.string("type") == "estimate" -> {
                    estimates++
                    null
                }

                else -> packetOf(feature, properties).also { if (it == null) skipped++ }
            }
        }
        return WardriveImportResult(packets, estimates, skipped)
    }

    private fun JsonObject.primitive(key: String): JsonPrimitive? = get(key) as? JsonPrimitive

    private fun JsonObject.string(key: String): String? = primitive(key)?.takeIf { it.isString }?.content

    private fun JsonObject.int(key: String): Int? = primitive(key)?.intOrNull

    private fun JsonObject.float(key: String): Float? = primitive(key)?.floatOrNull?.takeIf { it.isFinite() }

    private fun JsonObject.double(key: String): Double? = primitive(key)?.doubleOrNull?.takeIf { it.isFinite() }

    /** `!0a1b2c3d` back to the node number. */
    private fun nodeNum(id: String?): Int? = id?.takeIf { it.startsWith("!") }?.drop(1)?.toUIntOrNull(HEX)?.toInt()

    private fun packetOf(feature: JsonObject?, properties: JsonObject?): WardrivePacket? {
        val coordinates = ((feature?.get("geometry") as? JsonObject)?.get("coordinates") as? JsonArray)
        val longitude = (coordinates?.getOrNull(0) as? JsonPrimitive)?.doubleOrNull
        val latitude = (coordinates?.getOrNull(1) as? JsonPrimitive)?.doubleOrNull
        val time = properties?.primitive("time_ms")?.longOrNull
        val located = latitude != null && longitude != null
        if (properties == null || properties.string("type") != "packet" || time == null || !located) return null
        return WardrivePacket(
            sessionId = 0,
            time = time,
            latitude = latitude,
            longitude = longitude,
            altitude = properties.double("altitude_m"),
            accuracy = properties.float("accuracy_m"),
            speed = properties.float("speed_mps"),
            bearing = properties.float("bearing_deg"),
            // The export wrote "ok" or "stale" from this age; a file without it keeps the fix it claimed.
            fixAgeMillis =
            properties.primitive("fix_age_ms")?.longOrNull
                ?: FRESH_FIX_MS.takeIf { properties.string("fix") == "ok" },
            kind =
            WardriveKind.entries.firstOrNull { it.name.equals(properties.string("kind"), ignoreCase = true) }
                ?: WardriveKind.MESHTASTIC,
            fromNum = nodeNum(properties.string("from")) ?: 0,
            toNum = nodeNum(properties.string("to")) ?: 0,
            packetId = properties.primitive("packet_id")?.longOrNull?.toInt() ?: 0,
            portNum = properties.int("port") ?: 0,
            channel = properties.int("channel") ?: 0,
            encrypted = properties.primitive("encrypted")?.booleanOrNull ?: false,
            relayNode = properties.int("relay_node"),
            hopStart = properties.int("hop_start"),
            hopLimit = properties.int("hop_limit"),
            hopsAway = properties.int("hops_away"),
            rssi = properties.int("rssi_dbm"),
            snr = properties.float("snr_db"),
            remoteSnr = properties.float("remote_snr_db"),
            frequencyError = properties.float("frequency_error_hz"),
            codingRate = properties.int("coding_rate"),
            sfTier = properties.int("rx_sf_tier"),
            jcRoute = properties.int("jc_route"),
            jcPayload = properties.int("jc_payload"),
            jcPath = properties.string("jc_path"),
            jcPathHashSize = properties.int("jc_path_hash_size"),
            jcSender = properties.string("jc_sender"),
            jcName = properties.string("jc_name"),
        )
    }
}
