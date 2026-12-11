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
import org.koin.core.annotation.Single
import org.meshtastic.core.repository.MeshCoreCompanionFile
import java.io.File

/** The virtual companion's chats and contacts in the app's private files, written through a temp file. */
@Single(binds = [MeshCoreCompanionFile::class])
class MeshCoreCompanionFileImpl(private val app: Application) : MeshCoreCompanionFile {
    private val file: File
        get() = File(app.filesDir, FILE)

    override fun read(): String? = file.takeIf { it.exists() }?.readText()

    override fun write(text: String) {
        val temp = File(app.filesDir, "$FILE.tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            file.writeText(text)
            temp.delete()
        }
    }

    private companion object {
        const val FILE = "meshcore_companion.json"
    }
}
