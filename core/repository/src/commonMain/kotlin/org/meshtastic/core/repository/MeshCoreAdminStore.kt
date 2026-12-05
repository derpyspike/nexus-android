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

/** The app's own MeshCore identity as stored: hex of the 32-byte public key and the 64-byte expanded private key. */
data class StoredMeshCoreIdentity(val publicKeyHex: String, val privateKeyHex: String)

/**
 * Encrypted storage for remote repeater admin: the app's MeshCore identity, and the repeater keys the user confirmed
 * before sending a password to them.
 *
 * Platform implementations use secure storage (EncryptedSharedPreferences on Android, a keystore-encrypted file on
 * desktop). Repeater passwords are never stored.
 */
interface MeshCoreAdminStore {
    fun identity(): StoredMeshCoreIdentity?

    fun saveIdentity(identity: StoredMeshCoreIdentity)

    /** Public keys (hex) the user confirmed as the repeater they meant. */
    fun trustedKeys(): Set<String>

    fun trust(publicKeyHex: String)
}
