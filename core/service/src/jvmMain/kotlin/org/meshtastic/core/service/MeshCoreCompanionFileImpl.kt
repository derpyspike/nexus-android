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

import org.koin.core.annotation.Single
import org.meshtastic.core.database.createOwnerOnlyDirectories
import org.meshtastic.core.database.desktopDataDir
import org.meshtastic.core.database.ensureOwnerOnlyFile
import org.meshtastic.core.repository.MeshCoreCompanionFile
import java.io.File

/**
 * The virtual companion's chats and contacts on desktop: `$MESHTASTIC_DATA_DIR/meshcore/companion.json`, owner only.
 */
@Single(binds = [MeshCoreCompanionFile::class])
class MeshCoreCompanionFileImpl(dataDir: File = File(desktopDataDir())) : MeshCoreCompanionFile {
    private val dir: File by lazy { File(dataDir, DIR).also(::createOwnerOnlyDirectories) }

    override fun read(): String? = File(dir, FILE).takeIf { it.exists() }?.readText()

    override fun write(text: String) {
        val temp = File(dir, "$FILE.tmp")
        ensureOwnerOnlyFile(temp)
        temp.writeText(text)
        if (!temp.renameTo(File(dir, FILE))) {
            File(dir, FILE).writeText(text)
            temp.delete()
        }
    }

    private companion object {
        const val DIR = "meshcore"
        const val FILE = "companion.json"
    }
}
