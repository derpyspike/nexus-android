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

import co.touchlab.kermit.Logger
import org.koin.core.annotation.Single
import org.meshtastic.core.database.createOwnerOnlyDirectories
import org.meshtastic.core.database.desktopDataDir
import org.meshtastic.core.database.ensureOwnerOnlyFile
import org.meshtastic.core.repository.MeshCoreAdminStore
import org.meshtastic.core.repository.StoredMeshCoreIdentity
import java.io.File
import javax.crypto.SecretKey

/**
 * The app's MeshCore identity and confirmed repeater keys for desktop, in one AES-256-GCM file under
 * `$MESHTASTIC_DATA_DIR/meshcore/` like [LockdownPassphraseStoreImpl]; see [DesktopKeystoreCipher].
 *
 * Content: the public key hex, the private key hex, then one confirmed repeater key per line.
 */
@Single(binds = [MeshCoreAdminStore::class])
@Suppress("TooGenericExceptionCaught")
class MeshCoreAdminStoreImpl(dataDir: File = File(desktopDataDir())) : MeshCoreAdminStore {

    private val dir: File by lazy { File(dataDir, DIR).also(::createOwnerOnlyDirectories) }

    private val cipher by lazy { DesktopKeystoreCipher(dir, KEY_ALIAS, KEYSTORE_PASSWORD) }

    private val masterKey: SecretKey? by lazy {
        try {
            cipher.loadOrCreateMasterKey()
        } catch (e: Exception) {
            Logger.e(e) { "MeshCore admin: failed to initialize desktop keystore" }
            null
        }
    }

    private val file: File
        get() = File(dir, FILE)

    @Suppress("ReturnCount")
    private fun readLines(): List<String> {
        val key = masterKey ?: return emptyList()
        if (!file.exists()) return emptyList()
        return try {
            cipher.decrypt(key, file.readBytes()).decodeToString().lines()
        } catch (e: Exception) {
            Logger.e(e) { "MeshCore admin: failed to read store" }
            emptyList()
        }
    }

    private fun write(identity: StoredMeshCoreIdentity?, trusted: Set<String>) {
        val key = masterKey ?: error("MeshCore admin: keystore unavailable")
        val lines = listOf(identity?.publicKeyHex.orEmpty(), identity?.privateKeyHex.orEmpty()) + trusted.sorted()
        ensureOwnerOnlyFile(file)
        file.writeBytes(cipher.encrypt(key, lines.joinToString("\n").encodeToByteArray()))
    }

    override fun identity(): StoredMeshCoreIdentity? {
        val lines = readLines()
        if (lines.size < 2 || lines[0].isBlank() || lines[1].isBlank()) return null
        return StoredMeshCoreIdentity(lines[0], lines[1])
    }

    override fun saveIdentity(identity: StoredMeshCoreIdentity) = write(identity, trustedKeys())

    override fun trustedKeys(): Set<String> = readLines().drop(2).filter { it.isNotBlank() }.toSet()

    override fun trust(publicKeyHex: String) = write(identity(), trustedKeys() + publicKeyHex)

    private companion object {
        const val DIR = "meshcore"
        const val FILE = "admin.enc"
        const val KEY_ALIAS = "meshcore_admin_master"

        // Same desktop at-rest threat model as the lockdown store.
        val KEYSTORE_PASSWORD = "meshtastic-meshcore-admin".toCharArray()
    }
}
