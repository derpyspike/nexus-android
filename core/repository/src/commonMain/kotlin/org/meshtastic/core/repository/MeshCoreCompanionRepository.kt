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
package org.meshtastic.core.repository

import kotlinx.coroutines.flow.StateFlow
import org.meshtastic.core.model.CompanionData
import org.meshtastic.core.model.CompanionProfile
import org.meshtastic.core.model.MeshCoreShare
import org.meshtastic.core.model.RawTunnelPacket

/** Why a send did not go out. */
enum class CompanionSendResult {
    SENT,

    /** No profile name yet; adverts and channel messages need one. */
    NO_NAME,

    /** The app's MeshCore identity could not be loaded. */
    NO_IDENTITY,
    TOO_LONG,
    UNKNOWN_TARGET,

    /** The radio did not take the frame (disconnected, or RAW mode off on the way out). */
    NOT_SENT,
}

/** Where a room server sign-in stands. */
enum class RoomLogin {
    WAITING,
    SIGNED_IN,
    NO_ANSWER,
}

/**
 * The virtual MeshCore companion: a MeshCore chat node that lives in the app with the app's own identity and uses the
 * connected radio's raw tunnel as its antenna. It hears what the radio hears, so it is offline while disconnected.
 */
@Suppress("TooManyFunctions")
interface MeshCoreCompanionRepository {
    /** The companion's public key (hex) once the identity is loaded; null before that or when it failed. */
    val publicKeyHex: StateFlow<String?>

    val data: StateFlow<CompanionData>

    /** Room server sign-ins asked for in this app run, by public key hex. */
    val rooms: StateFlow<Map<String, RoomLogin>>

    /** Reads a raw frame the radio heard. Called for every MeshCore frame, whatever screen is open. */
    suspend fun receive(packet: RawTunnelPacket)

    suspend fun setProfile(profile: CompanionProfile)

    /** Sends a signed advert: [flood] across the mesh, otherwise zero-hop to nodes in direct range only. */
    suspend fun sendAdvert(flood: Boolean): CompanionSendResult

    suspend fun sendText(contactKeyHex: String, text: String): CompanionSendResult

    suspend fun sendChannel(channelKeyHex: String, text: String): CompanionSendResult

    /** Signs in to a room server so it pushes its posts; an empty password signs in as guest where allowed. */
    suspend fun loginRoom(contactKeyHex: String, password: String): CompanionSendResult

    /** Adds a contact or channel from a link or QR code; false when it was already there or is our own key. */
    suspend fun addShared(share: MeshCoreShare): Boolean

    suspend fun removeContact(publicKeyHex: String)

    suspend fun setFavourite(publicKeyHex: String, favourite: Boolean)

    /** Forgets the learned route, so the next DM floods and learns a new one. */
    suspend fun resetPath(publicKeyHex: String)

    suspend fun addChannel(name: String, keyHex: String): Boolean

    suspend fun removeChannel(keyHex: String)

    /** Sets one channel's region: a name, `CompanionChannel.NO_REGION` for none, or null to follow the default. */
    suspend fun setChannelRegion(keyHex: String, region: String?)

    /** Sets the region our floods to one contact use, with the same values as [setChannelRegion]. */
    suspend fun setContactRegion(publicKeyHex: String, region: String?)

    suspend fun markRead(conversation: String)

    suspend fun clearConversation(conversation: String)
}

/** Where the companion keeps [CompanionData]: one app-wide file, not the per-radio database. */
interface MeshCoreCompanionFile {
    fun read(): String?

    fun write(text: String)
}
