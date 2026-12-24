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
package org.meshtastic.feature.node.jencore.companion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okio.ByteString.Companion.toByteString
import org.jetbrains.compose.resources.StringResource
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.model.CompanionConversation
import org.meshtastic.core.model.CompanionData
import org.meshtastic.core.model.CompanionProfile
import org.meshtastic.core.model.MeshCoreChannel
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.model.MeshCoreShare
import org.meshtastic.core.model.RawTunnelContact
import org.meshtastic.core.model.meshCoreRegionsWith
import org.meshtastic.core.model.parseMeshCoreShare
import org.meshtastic.core.model.util.platformRandomBytes
import org.meshtastic.core.repository.CompanionSendResult
import org.meshtastic.core.repository.JenCoreRawRepository
import org.meshtastic.core.repository.MeshCoreCompanionRepository
import org.meshtastic.core.repository.RoomLogin
import org.meshtastic.core.repository.UiPrefs
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.UiText
import org.meshtastic.core.resources.companion_added
import org.meshtastic.core.resources.companion_advert_sent
import org.meshtastic.core.resources.companion_already_known
import org.meshtastic.core.resources.companion_bad_link
import org.meshtastic.core.resources.companion_need_name
import org.meshtastic.core.resources.companion_no_identity
import org.meshtastic.core.resources.companion_not_sent
import org.meshtastic.core.resources.companion_too_long
import org.meshtastic.core.resources.companion_unknown_target
import org.meshtastic.core.ui.util.SnackbarManager
import org.meshtastic.core.ui.viewmodel.stateInWhileSubscribed

/** The virtual companion's screens: chats, channels, contacts and the "me" card. */
@KoinViewModel
@Suppress("TooManyFunctions")
class CompanionViewModel(
    private val companion: MeshCoreCompanionRepository,
    rawRepository: JenCoreRawRepository,
    private val snackbarManager: SnackbarManager,
    uiPrefs: UiPrefs,
) : ViewModel() {
    val data: StateFlow<CompanionData> = companion.data
    val publicKeyHex: StateFlow<String?> = companion.publicKeyHex
    val rooms: StateFlow<Map<String, RoomLogin>> = companion.rooms
    val heard: StateFlow<List<RawTunnelContact>> =
        rawRepository.observeContacts().stateInWhileSubscribed(initialValue = emptyList())

    /** Region names to scope floods to: the known ones and those saved from the region scan. */
    val regionNames: StateFlow<List<String>> =
        uiPrefs.meshCoreRegions
            .map { saved -> meshCoreRegionsWith(saved).map { it.name } }
            .stateInWhileSubscribed(initialValue = emptyList())

    /** Path hashes to names, from the heard contacts. */
    val hashNames: StateFlow<MeshCoreHashNames> =
        heard
            .map { MeshCoreHashNames.from(it) }
            .stateInWhileSubscribed(initialValue = MeshCoreHashNames.from(emptyList()))

    private val _open = MutableStateFlow<String?>(null)

    /** The conversation shown, or null for the lists. */
    val open: StateFlow<String?> = _open.asStateFlow()

    fun openConversation(conversation: String?) {
        _open.value = conversation
        conversation?.let { viewModelScope.launch { companion.markRead(it) } }
    }

    fun markRead(conversation: String) {
        viewModelScope.launch { companion.markRead(conversation) }
    }

    fun setProfile(profile: CompanionProfile) {
        viewModelScope.launch { companion.setProfile(profile) }
    }

    fun sendAdvert(flood: Boolean) {
        viewModelScope.launch {
            val result = companion.sendAdvert(flood)
            if (result == CompanionSendResult.SENT) say(Res.string.companion_advert_sent) else report(result)
        }
    }

    fun sendText(contactKeyHex: String, text: String) {
        viewModelScope.launch { report(companion.sendText(contactKeyHex, text)) }
    }

    fun sendChannel(channelKeyHex: String, text: String) {
        viewModelScope.launch { report(companion.sendChannel(channelKeyHex, text)) }
    }

    fun loginRoom(contactKeyHex: String, password: String) {
        viewModelScope.launch { report(companion.loginRoom(contactKeyHex, password)) }
    }

    /** Opens the DM with a heard contact, adding it to the companion's contacts first when needed. */
    fun message(contact: RawTunnelContact) {
        viewModelScope.launch {
            companion.addShared(MeshCoreShare.Contact(contact.name, contact.publicKey, contact.nodeType ?: 1))
            openConversation(CompanionConversation.dm(contact.publicKey.hex()))
        }
    }

    /** Adds what a pasted or scanned link describes. */
    fun addFromLink(text: String) {
        viewModelScope.launch {
            val share = parseMeshCoreShare(text)
            when {
                share == null -> say(Res.string.companion_bad_link)
                companion.addShared(share) -> say(Res.string.companion_added)
                else -> say(Res.string.companion_already_known)
            }
        }
    }

    /** Joins a hashtag channel (`#name`), or a private one with [keyHex]; an empty key makes a new random one. */
    fun addChannel(name: String, keyHex: String) {
        val trimmed = name.trim()
        val key =
            when {
                keyHex.isNotBlank() -> keyHex.trim()
                trimmed.startsWith("#") -> MeshCoreChannel.hashtag(trimmed).key.hex()
                else -> platformRandomBytes(CHANNEL_KEY_SIZE).toByteString().hex()
            }
        viewModelScope.launch {
            if (companion.addChannel(trimmed, key)) {
                say(Res.string.companion_added)
            } else {
                say(Res.string.companion_bad_link)
            }
        }
    }

    fun setChannelRegion(keyHex: String, region: String?) {
        viewModelScope.launch { companion.setChannelRegion(keyHex, region) }
    }

    fun setContactRegion(publicKeyHex: String, region: String?) {
        viewModelScope.launch { companion.setContactRegion(publicKeyHex, region) }
    }

    fun removeChannel(keyHex: String) {
        viewModelScope.launch { companion.removeChannel(keyHex) }
    }

    fun removeContact(keyHex: String) {
        viewModelScope.launch { companion.removeContact(keyHex) }
    }

    fun setFavourite(keyHex: String, favourite: Boolean) {
        viewModelScope.launch { companion.setFavourite(keyHex, favourite) }
    }

    fun resetPath(keyHex: String) {
        viewModelScope.launch { companion.resetPath(keyHex) }
    }

    fun clearConversation(conversation: String) {
        viewModelScope.launch { companion.clearConversation(conversation) }
    }

    private suspend fun report(result: CompanionSendResult) {
        val text =
            when (result) {
                CompanionSendResult.SENT -> return
                CompanionSendResult.NO_NAME -> Res.string.companion_need_name
                CompanionSendResult.NO_IDENTITY -> Res.string.companion_no_identity
                CompanionSendResult.TOO_LONG -> Res.string.companion_too_long
                CompanionSendResult.UNKNOWN_TARGET -> Res.string.companion_unknown_target
                CompanionSendResult.NOT_SENT -> Res.string.companion_not_sent
            }
        say(text)
    }

    private suspend fun say(text: StringResource) {
        snackbarManager.showSnackbar(UiText.Resource(text).resolve())
    }

    private companion object {
        const val CHANNEL_KEY_SIZE = 16
    }
}
