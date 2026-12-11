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

import kotlinx.serialization.Serializable

/** How the virtual companion presents itself. An empty [name] means no advert is sent until one is typed. */
@Serializable
data class CompanionProfile(
    val name: String = "",
    /** Put the connected node's position in adverts. */
    val shareLocation: Boolean = false,
    /** Add every node whose signed advert is heard; off adds contacts by hand or link only. */
    val autoAdd: Boolean = true,
    /** Bytes each repeater adds to the path of our floods: 1, 2 or 3. */
    val pathHashSize: Int = 1,
    /** Region our floods are scoped to (`#es`), or null for unscoped floods. */
    val regionScope: String? = null,
)

/** A MeshCore contact of the virtual companion. */
@Serializable
data class CompanionContact(
    val publicKeyHex: String,
    val name: String,
    val nodeType: Int = MeshCoreNodeType.CHAT,
    val favourite: Boolean = false,
    /** Path length byte of the learned route, see [MeshCoreRoute.Direct]; null floods. */
    val outPathLength: Int? = null,
    val outPathHex: String? = null,
    /** Phone time of the last advert or message heard from it, epoch millis; 0 for a contact never heard. */
    val lastHeard: Long = 0,
    /** Sender clock of its newest advert, epoch seconds; older or equal adverts are ignored, as MeshCore does. */
    val advertTimestamp: Long = 0,
    val latitudeI: Int? = null,
    val longitudeI: Int? = null,
    /** Added from a link or QR code rather than an advert heard on air. */
    val manual: Boolean = false,
    /** Region our floods to it go to: null the default one, [CompanionChannel.NO_REGION] none. */
    val regionScope: String? = null,
) {
    val hops: Int?
        get() = outPathLength?.let { it and PATH_COUNT_MASK }
}

private const val PATH_COUNT_MASK = 0x3F

/** A group channel the companion reads and writes. [keyHex] is 16 bytes (or 32) of hex. */
@Serializable
data class CompanionChannel(
    val name: String,
    val keyHex: String,
    /** Region for this channel's messages; null follows [CompanionProfile.regionScope], [NO_REGION] sends unscoped. */
    val regionScope: String? = null,
) {
    companion object {
        const val NO_REGION = ""
    }
}

@Serializable
enum class CompanionDelivery {
    /** Waiting for its ACK; retried up to [COMPANION_MAX_ATTEMPTS] times. */
    SENDING,

    /** Channel message handed to the radio; channels have no ACK. */
    SENT,
    DELIVERED,

    /** No ACK after every attempt. */
    FAILED,
    RECEIVED,
}

const val COMPANION_MAX_ATTEMPTS = 3

/** One DM or channel message. */
@Serializable
data class CompanionMessage(
    val id: String,
    /** [CompanionConversation] key. */
    val conversation: String,
    val outgoing: Boolean,
    /** Who wrote it, as named in the message or the contact list; null for our own. */
    val sender: String? = null,
    val text: String,
    /** The writer's clock, epoch seconds. */
    val timestamp: Long,
    /** Phone time it was sent or heard, epoch millis. */
    val at: Long,
    val delivery: CompanionDelivery,
    val attempts: Int = 0,
    val roundTripMillis: Long? = null,
    /** Copies of our own channel message heard back from repeaters. */
    val echoes: Int = 0,
    val rssi: Int? = null,
    val snr: Float? = null,
    /** Repeaters the message came through; null when unknown. */
    val hops: Int? = null,
    /** ACK code we wait for (hex), for the attempt in flight. */
    val ackHex: String? = null,
    /** MeshCore route type of the copy heard first (or that we sent). */
    val routeType: Int? = null,
    /** Path hashes (hex) of the copy heard first, oldest hop first. */
    val path: List<String> = emptyList(),
    val hashSize: Int? = null,
    /** Region the transport code names, or the one we scoped it to. */
    val region: String? = null,
    val frequencyError: Float? = null,
    val codingRate: Int? = null,
    /** Raw Nexus `rx_sf_tier`. */
    val sfTier: Int? = null,
    /** Copies heard of a received message. */
    val copies: Int = 1,
    /** Other paths it was heard along (our own channel messages: each repeated copy), as `a1>b2` strings. */
    val otherPaths: List<String> = emptyList(),
)

/** Everything the companion keeps between app starts. */
@Serializable
data class CompanionData(
    val profile: CompanionProfile = CompanionProfile(),
    val contacts: List<CompanionContact> = emptyList(),
    val channels: List<CompanionChannel> = listOf(CompanionChannel("Public", MESHCORE_PUBLIC_KEY_HEX)),
    val messages: List<CompanionMessage> = emptyList(),
    /** Phone time each conversation was last opened, epoch millis. */
    val lastRead: Map<String, Long> = emptyMap(),
) {
    fun unread(conversation: String): Int {
        val since = lastRead[conversation] ?: 0
        return messages.count { it.conversation == conversation && !it.outgoing && it.at > since }
    }
}

const val MESHCORE_PUBLIC_KEY_HEX = "8b3387e9c5cdea6ac9e5edbaa115cd72"

/** Conversation keys: one per contact, one per channel key. */
object CompanionConversation {
    private const val DM = "dm:"
    private const val CHANNEL = "ch:"

    fun dm(publicKeyHex: String) = DM + publicKeyHex

    fun channel(keyHex: String) = CHANNEL + keyHex

    fun contactKey(conversation: String): String? = conversation.removePrefix(DM).takeIf { conversation.startsWith(DM) }

    fun channelKey(conversation: String): String? =
        conversation.removePrefix(CHANNEL).takeIf { conversation.startsWith(CHANNEL) }
}
