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

package org.meshtastic.core.model

import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.meshtastic.core.common.util.formatString

/**
 * A Reticulum packet as the Nexus raw tunnel forwards it (RNode frames without the 1-byte RNode header), read as
 * `RNS/Packet.py` unpacks it. Only the header and announces can be read; other payloads are encrypted.
 */
data class ReticulumPacket(
    /** Interface access code present: the rest of the header is masked and cannot be read without the IFAC key. */
    val ifac: Boolean,
    val headerType: Int,
    val contextFlag: Boolean,
    /** 0 broadcast, 1 transport. */
    val transportType: Int,
    val destinationType: Int,
    val packetType: Int,
    val hops: Int,
    val transportId: ByteString?,
    val destinationHash: ByteString?,
    val context: Int?,
    val data: ByteString,
    val announce: ReticulumAnnounce?,
) {
    val packetTypeName: String
        get() = RETICULUM_PACKET_TYPES.getOrElse(packetType) { "TYPE_$packetType" }

    val destinationTypeName: String
        get() = RETICULUM_DESTINATION_TYPES.getOrElse(destinationType) { "DEST_$destinationType" }

    val contextName: String?
        get() = context?.let { RETICULUM_CONTEXTS[it] ?: formatString("0x%02X", it) }
}

/** The readable part of an announce. */
data class ReticulumAnnounce(
    /** 64 bytes: X25519 encryption key, then the Ed25519 signing key. */
    val publicKey: ByteString,
    val nameHash: ByteString,
    val randomHash: ByteString,
    val ratchet: ByteString?,
    val signature: ByteString,
    val appData: ByteString,
    /** The well-known destination name the name hash matches, such as `lxmf.delivery`; null when unknown. */
    val aspect: String?,
    /** A display name read from the app data (LXMF msgpack, or plain UTF-8). */
    val displayName: String?,
    val signatureValid: Boolean,
    /** True when the destination hash is the one this identity and name give, so the announce is not replayed. */
    val destinationValid: Boolean,
) {
    /** Sender's clock when it announced, in epoch seconds: the last 5 bytes of the random hash. */
    val emittedSeconds: Long
        get() = (5 until 10).fold(0L) { acc, i -> (acc shl 8) or (randomHash[i].toLong() and 0xFF) }

    /** The identity hash (first 16 bytes of SHA-256 over the public key), as `rnid` prints it. */
    val identityHash: ByteString
        get() = publicKey.sha256().substring(0, HASH_SIZE)
}

private const val HASH_SIZE = 16
private const val KEY_SIZE = 64
private const val NAME_HASH_SIZE = 10
private const val RANDOM_HASH_SIZE = 10
private const val RATCHET_SIZE = 32
private const val SIGNATURE_SIZE = 64
private const val MAX_HOPS = 128
private const val ANNOUNCE = 0x01

val RETICULUM_PACKET_TYPES = listOf("DATA", "ANNOUNCE", "LINKREQUEST", "PROOF")
val RETICULUM_DESTINATION_TYPES = listOf("SINGLE", "GROUP", "PLAIN", "LINK")

val RETICULUM_CONTEXTS: Map<Int, String> =
    mapOf(
        0x00 to "NONE",
        0x01 to "RESOURCE",
        0x02 to "RESOURCE_ADV",
        0x03 to "RESOURCE_REQ",
        0x04 to "RESOURCE_HMU",
        0x05 to "RESOURCE_PRF",
        0x06 to "RESOURCE_ICL",
        0x07 to "RESOURCE_RCL",
        0x08 to "CACHE_REQUEST",
        0x09 to "REQUEST",
        0x0A to "RESPONSE",
        0x0B to "PATH_RESPONSE",
        0x0C to "COMMAND",
        0x0D to "COMMAND_STATUS",
        0x0E to "CHANNEL",
        0xFA to "KEEPALIVE",
        0xFB to "LINKIDENTIFY",
        0xFC to "LINKCLOSE",
        0xFD to "LINKPROOF",
        0xFE to "LRRTT",
        0xFF to "LRPROOF",
    )

/** Destination names whose 10-byte name hash the app recognises in announces. */
private val KNOWN_ASPECTS =
    listOf(
        "lxmf.delivery",
        "lxmf.propagation",
        "nomadnetwork.node",
        "rnstransport.remote.management",
        "rnstransport.info.blackhole",
        "rnstransport.path.request",
        "rnstransport.tunnel.synthesize",
        "rnsh",
        "call.audio",
        "lxst.telephony",
    )
        .associateBy { it.encodeUtf8().sha256().substring(0, NAME_HASH_SIZE) }

/** Reads [frame] as a Reticulum packet; null when it is too short or has an impossible hop count. */
@Suppress("ReturnCount")
fun parseReticulumPacket(frame: ByteString): ReticulumPacket? {
    if (frame.size < 2) return null
    val flags = frame[0].toInt() and 0xFF
    val hops = frame[1].toInt() and 0xFF
    val ifac = flags and 0x80 != 0
    val headerType = (flags shr 6) and 1
    val base =
        ReticulumPacket(
            ifac = ifac,
            headerType = headerType,
            contextFlag = flags and 0x20 != 0,
            transportType = (flags shr 4) and 1,
            destinationType = (flags shr 2) and 3,
            packetType = flags and 3,
            hops = hops,
            transportId = null,
            destinationHash = null,
            context = null,
            data = frame.substring(2),
            announce = null,
        )
    if (ifac) return base
    if (hops >= MAX_HOPS) return null
    var at = 2
    val transportId =
        if (headerType == 1) {
            if (frame.size < at + HASH_SIZE) return null
            frame.substring(at, at + HASH_SIZE).also { at += HASH_SIZE }
        } else {
            null
        }
    if (frame.size < at + HASH_SIZE + 1) return null
    val destination = frame.substring(at, at + HASH_SIZE)
    at += HASH_SIZE
    val context = frame[at].toInt() and 0xFF
    val data = frame.substring(at + 1)
    val packet = base.copy(transportId = transportId, destinationHash = destination, context = context, data = data)
    return if (packet.packetType == ANNOUNCE) {
        packet.copy(announce = readAnnounce(packet, destination, data))
    } else {
        packet
    }
}

@Suppress("ReturnCount")
private fun readAnnounce(packet: ReticulumPacket, destination: ByteString, data: ByteString): ReticulumAnnounce? {
    val ratchetSize = if (packet.contextFlag) RATCHET_SIZE else 0
    val fixed = KEY_SIZE + NAME_HASH_SIZE + RANDOM_HASH_SIZE + ratchetSize + SIGNATURE_SIZE
    if (data.size < fixed) return null
    var at = 0
    fun take(size: Int) = data.substring(at, at + size).also { at += size }
    val publicKey = take(KEY_SIZE)
    val nameHash = take(NAME_HASH_SIZE)
    val randomHash = take(RANDOM_HASH_SIZE)
    val ratchet = if (ratchetSize > 0) take(ratchetSize) else null
    val signature = take(SIGNATURE_SIZE)
    val appData = data.substring(at)
    val signed =
        destination.toByteArray() +
            publicKey.toByteArray() +
            nameHash.toByteArray() +
            randomHash.toByteArray() +
            (ratchet?.toByteArray() ?: ByteArray(0)) +
            appData.toByteArray()
    val identityHash = publicKey.sha256().substring(0, HASH_SIZE)
    val expected = okio.Buffer().write(nameHash).write(identityHash).readByteString().sha256().substring(0, HASH_SIZE)
    return ReticulumAnnounce(
        publicKey = publicKey,
        nameHash = nameHash,
        randomHash = randomHash,
        ratchet = ratchet,
        signature = signature,
        appData = appData,
        aspect = KNOWN_ASPECTS[nameHash],
        displayName = reticulumDisplayName(appData),
        signatureValid =
        Curve25519.verify(signed, signature.toByteArray(), publicKey.substring(32, KEY_SIZE).toByteArray()),
        destinationValid = expected == destination,
    )
}

/**
 * The name in an announce's app data: LXMF and newer NomadNet send a msgpack array whose first item is the name (bin or
 * str), older ones the plain UTF-8 name. Null when neither reads as text.
 */
@Suppress("ReturnCount", "CyclomaticComplexMethod")
fun reticulumDisplayName(appData: ByteString): String? {
    if (appData.size == 0) return null
    val first = appData[0].toInt() and 0xFF
    if (first in 0x91..0x9F && appData.size > 1) {
        val tag = appData[1].toInt() and 0xFF
        val (start, length) =
            when {
                tag in 0xA0..0xBF -> 2 to (tag and 0x1F)
                (tag == 0xC4 || tag == 0xD9) && appData.size > 2 -> 3 to (appData[2].toInt() and 0xFF)
                else -> return null
            }
        if (start + length > appData.size) return null
        return appData.substring(start, start + length).utf8().takeIf { it.isPrintable() }
    }
    return appData.utf8().takeIf { it.isPrintable() }
}

private fun String.isPrintable(): Boolean = isNotBlank() && none { it == '�' || (it.isISOControl() && it != '\n') }
