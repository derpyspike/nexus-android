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
package org.meshtastic.core.service

import android.app.Application
import android.content.SharedPreferences
import org.koin.core.annotation.Single
import org.meshtastic.core.repository.MeshCoreAdminStore
import org.meshtastic.core.repository.StoredMeshCoreIdentity

/** The app's MeshCore identity and confirmed repeater keys, in [openEncryptedPreferences]. */
@Single(binds = [MeshCoreAdminStore::class])
class MeshCoreAdminStoreImpl(app: Application) : MeshCoreAdminStore {

    private val prefs: SharedPreferences? by lazy { openEncryptedPreferences(app, PREFS_FILE_NAME) }

    private fun requirePrefs(): SharedPreferences = prefs ?: error("Encrypted MeshCore admin store unavailable")

    @Suppress("ReturnCount")
    override fun identity(): StoredMeshCoreIdentity? {
        val p = prefs ?: return null
        val public = p.getString(PUBLIC_KEY, null) ?: return null
        val private = p.getString(PRIVATE_KEY, null) ?: return null
        return StoredMeshCoreIdentity(public, private)
    }

    override fun saveIdentity(identity: StoredMeshCoreIdentity) {
        requirePrefs()
            .edit()
            .putString(PUBLIC_KEY, identity.publicKeyHex)
            .putString(PRIVATE_KEY, identity.privateKeyHex)
            .commit()
    }

    override fun trustedKeys(): Set<String> = prefs?.getStringSet(TRUSTED, null)?.toSet().orEmpty()

    override fun trust(publicKeyHex: String) {
        requirePrefs().edit().putStringSet(TRUSTED, trustedKeys() + publicKeyHex).apply()
    }

    private companion object {
        const val PREFS_FILE_NAME = "meshcore_admin_store"
        const val PUBLIC_KEY = "identity_public"
        const val PRIVATE_KEY = "identity_private"
        const val TRUSTED = "trusted_keys"
    }
}
