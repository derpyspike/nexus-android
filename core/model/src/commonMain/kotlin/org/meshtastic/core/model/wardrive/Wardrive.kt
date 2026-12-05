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

/**
 * Where a logged reception came from: the Meshtastic mesh, or a frame the Nexus raw tunnel forwarded from MeshCore
 * (JenCore) or RNode/Reticulum. Sessions recorded before 2.8.501 stored RNode frames as [JENCORE].
 */
enum class WardriveKind {
    MESHTASTIC,
    JENCORE,
    RNODE,
}

/** One logging run. [endedAt] is null while it is still recording. */
data class WardriveSession(
    val id: Long,
    val name: String,
    val startedAt: Long,
    val endedAt: Long?,
    val packetCount: Int,
)

/**
 * One packet heard over the radio during a session, stamped with the phone's position at that moment.
 *
 * The position fields are null when the phone had no fix; the packet is kept anyway. [fixAgeMillis] is how old the fix
 * was when the packet arrived, so a reader can discount positions that lag behind a moving phone.
 */
data class WardrivePacket(
    val id: Long = 0,
    val sessionId: Long,
    val time: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val altitude: Double? = null,
    val accuracy: Float? = null,
    val speed: Float? = null,
    val bearing: Float? = null,
    val fixAgeMillis: Long? = null,
    val kind: WardriveKind = WardriveKind.MESHTASTIC,
    val fromNum: Int = 0,
    val toNum: Int = 0,
    val packetId: Int = 0,
    val portNum: Int = 0,
    val channel: Int = 0,
    val encrypted: Boolean = false,
    val relayNode: Int? = null,
    val hopStart: Int? = null,
    val hopLimit: Int? = null,
    val hopsAway: Int? = null,
    val rssi: Int? = null,
    val snr: Float? = null,
    /**
     * How the sender heard this node, in dB: only on a traceroute reply this node asked for that came back with no
     * relay in between, where the sender wrote the SNR of our request. Null on every other packet.
     */
    val remoteSnr: Float? = null,
    val frequencyError: Float? = null,
    val codingRate: Int? = null,
    /**
     * Raw Nexus `rx_sf_tier` (tag 68): spreading factor and TIER detector, see [org.meshtastic.core.model.RxSfTier].
     */
    val sfTier: Int? = null,
    val jcRoute: Int? = null,
    val jcPayload: Int? = null,
    val jcPath: String? = null,
    val jcPathHashSize: Int? = null,
    val jcSender: String? = null,
    val jcName: String? = null,
) {
    val hasFix: Boolean
        get() = latitude != null && longitude != null

    val fixState: WardriveFix
        get() =
            when {
                !hasFix -> WardriveFix.NONE
                fixAgeMillis == null || fixAgeMillis > STALE_FIX_MILLIS -> WardriveFix.STALE
                else -> WardriveFix.OK
            }

    companion object {
        /** A fix older than this when the packet arrived is flagged; at 50 km/h the phone moved about 140 m. */
        const val STALE_FIX_MILLIS = 10_000L
    }
}

enum class WardriveFix {
    OK,
    STALE,
    NONE,
}

/**
 * The transmitter a reception can be attributed to.
 *
 * A zero-hop Meshtastic packet was sent by the node itself, which is unambiguous. A relayed one only names the last
 * byte of the relaying node, shared by one node in 256. JenCore frames name a sender or path hash instead.
 */
sealed interface WardriveSource {
    val label: String

    data class Node(val num: Int) : WardriveSource {
        override val label: String
            get() = "!" + num.toUInt().toString(HEX).padStart(NODE_ID_CHARS, '0')
    }

    data class Relay(val byte: Int) : WardriveSource {
        override val label: String
            get() = "0x" + (byte and BYTE_MASK).toString(HEX).uppercase().padStart(2, '0')
    }

    data class JenCoreSender(val hash: String) : WardriveSource {
        override val label: String
            get() = "JC $hash"
    }

    data class JenCoreRelay(val hash: String) : WardriveSource {
        override val label: String
            get() = "JC relay $hash"
    }

    private companion object {
        const val HEX = 16
        const val NODE_ID_CHARS = 8
        const val BYTE_MASK = 0xFF
    }
}

/** The transmitter this reception was heard from, or null when the packet does not say. */
val WardrivePacket.source: WardriveSource?
    get() =
        when (kind) {
            WardriveKind.MESHTASTIC ->
                when {
                    hopsAway == 0 -> WardriveSource.Node(fromNum)
                    relayNode != null -> WardriveSource.Relay(relayNode)
                    else -> null
                }

            WardriveKind.RNODE -> null

            WardriveKind.JENCORE -> {
                val lastHop = jcLastPathHash()
                when {
                    lastHop != null -> WardriveSource.JenCoreRelay(lastHop)
                    jcSender != null -> WardriveSource.JenCoreSender(jcSender)
                    else -> null
                }
            }
        }

/** The last path entry is the repeater that transmitted the frame we heard. */
private fun WardrivePacket.jcLastPathHash(): String? {
    val path = jcPath?.takeIf { it.isNotEmpty() } ?: return null
    val chars = (jcPathHashSize ?: 1).coerceAtLeast(1) * 2
    return path.takeLast(chars)
}

/** Receptions that can be placed on a map and used for an estimate: a fix and an RSSI reading. */
fun List<WardrivePacket>.toSignalSamples(): List<SignalSample> = mapNotNull { packet ->
    val lat = packet.latitude
    val lon = packet.longitude
    val rssi = packet.rssi
    if (lat == null || lon == null || rssi == null) null else SignalSample(lat, lon, rssi)
}
