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
package org.meshtastic.core.database.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import org.meshtastic.core.model.wardrive.WardriveKind
import org.meshtastic.core.model.wardrive.WardrivePacket

/** One wardrive logging run; [endedAt] is null while it records. */
@Entity(tableName = "wardrive_session")
data class WardriveSessionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long? = null,
)

/** A session with the number of packets logged in it. */
data class WardriveSessionRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "packet_count") val packetCount: Int,
)

/**
 * One radio reception logged during a session with the phone's position at that moment. Position columns are NULL when
 * the phone had no fix. Deleting the session deletes its packets.
 */
@Entity(
    tableName = "wardrive_packet",
    foreignKeys =
    [
        ForeignKey(
            entity = WardriveSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["session_id"])],
)
data class WardrivePacketEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") val id: Long = 0,
    @ColumnInfo(name = "session_id") val sessionId: Long,
    @ColumnInfo(name = "time") val time: Long,
    @ColumnInfo(name = "latitude") val latitude: Double? = null,
    @ColumnInfo(name = "longitude") val longitude: Double? = null,
    @ColumnInfo(name = "altitude") val altitude: Double? = null,
    @ColumnInfo(name = "accuracy") val accuracy: Float? = null,
    @ColumnInfo(name = "speed") val speed: Float? = null,
    @ColumnInfo(name = "bearing") val bearing: Float? = null,
    @ColumnInfo(name = "fix_age_ms") val fixAgeMillis: Long? = null,
    /** [WardriveKind] name. */
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "from_num") val fromNum: Int,
    @ColumnInfo(name = "to_num") val toNum: Int,
    @ColumnInfo(name = "packet_id") val packetId: Int,
    @ColumnInfo(name = "port_num") val portNum: Int,
    @ColumnInfo(name = "channel") val channel: Int,
    @ColumnInfo(name = "encrypted") val encrypted: Boolean,
    @ColumnInfo(name = "relay_node") val relayNode: Int? = null,
    @ColumnInfo(name = "hop_start") val hopStart: Int? = null,
    @ColumnInfo(name = "hop_limit") val hopLimit: Int? = null,
    @ColumnInfo(name = "hops_away") val hopsAway: Int? = null,
    @ColumnInfo(name = "rssi") val rssi: Int? = null,
    @ColumnInfo(name = "snr") val snr: Float? = null,
    @ColumnInfo(name = "remote_snr") val remoteSnr: Float? = null,
    @ColumnInfo(name = "frequency_error") val frequencyError: Float? = null,
    @ColumnInfo(name = "coding_rate") val codingRate: Int? = null,
    @ColumnInfo(name = "sf_tier") val sfTier: Int? = null,
    @ColumnInfo(name = "jc_route") val jcRoute: Int? = null,
    @ColumnInfo(name = "jc_payload") val jcPayload: Int? = null,
    @ColumnInfo(name = "jc_path") val jcPath: String? = null,
    @ColumnInfo(name = "jc_path_hash_size") val jcPathHashSize: Int? = null,
    @ColumnInfo(name = "jc_sender") val jcSender: String? = null,
    @ColumnInfo(name = "jc_name") val jcName: String? = null,
)

fun WardrivePacket.asEntity() = WardrivePacketEntity(
    id = id,
    sessionId = sessionId,
    time = time,
    latitude = latitude,
    longitude = longitude,
    altitude = altitude,
    accuracy = accuracy,
    speed = speed,
    bearing = bearing,
    fixAgeMillis = fixAgeMillis,
    kind = kind.name,
    fromNum = fromNum,
    toNum = toNum,
    packetId = packetId,
    portNum = portNum,
    channel = channel,
    encrypted = encrypted,
    relayNode = relayNode,
    hopStart = hopStart,
    hopLimit = hopLimit,
    hopsAway = hopsAway,
    rssi = rssi,
    snr = snr,
    remoteSnr = remoteSnr,
    frequencyError = frequencyError,
    codingRate = codingRate,
    sfTier = sfTier,
    jcRoute = jcRoute,
    jcPayload = jcPayload,
    jcPath = jcPath,
    jcPathHashSize = jcPathHashSize,
    jcSender = jcSender,
    jcName = jcName,
)

fun WardrivePacketEntity.asExternalModel() = WardrivePacket(
    id = id,
    sessionId = sessionId,
    time = time,
    latitude = latitude,
    longitude = longitude,
    altitude = altitude,
    accuracy = accuracy,
    speed = speed,
    bearing = bearing,
    fixAgeMillis = fixAgeMillis,
    kind = WardriveKind.entries.firstOrNull { it.name == kind } ?: WardriveKind.MESHTASTIC,
    fromNum = fromNum,
    toNum = toNum,
    packetId = packetId,
    portNum = portNum,
    channel = channel,
    encrypted = encrypted,
    relayNode = relayNode,
    hopStart = hopStart,
    hopLimit = hopLimit,
    hopsAway = hopsAway,
    rssi = rssi,
    snr = snr,
    remoteSnr = remoteSnr,
    frequencyError = frequencyError,
    codingRate = codingRate,
    sfTier = sfTier,
    jcRoute = jcRoute,
    jcPayload = jcPayload,
    jcPath = jcPath,
    jcPathHashSize = jcPathHashSize,
    jcSender = jcSender,
    jcName = jcName,
)
