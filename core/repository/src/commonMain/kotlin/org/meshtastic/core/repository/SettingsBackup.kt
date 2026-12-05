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

/** How restoring a settings backup ended. */
sealed interface SettingsRestoreResult {
    /** [values] settings were written into [stores] groups; [skipped] entries had a shape this version cannot store. */
    data class Restored(val stores: Int, val values: Int, val skipped: Int) : SettingsRestoreResult

    /** The text is not a settings backup this app wrote. Nothing was changed. */
    data object NotABackup : SettingsRestoreResult
}

/**
 * Backs up and restores the app's own settings: everything kept in its preference stores, such as the look, the map and
 * filter choices, the Nexus channel, starred commands and texts held for later.
 *
 * It does not cover the databases (messages, nodes, wardrive sessions, the packet log): those are one file per radio
 * and have their own backup. The file can hold things that are private, such as custom map-tile addresses with keys in
 * them, so it should be kept like any other private file.
 */
interface SettingsBackup {
    /** The settings as JSON text. */
    suspend fun export(): String

    /**
     * Replaces the settings with those in [text]. Each group of settings in the file replaces the same group in the app
     * entirely; a group the file does not have is left alone.
     */
    suspend fun restore(text: String): SettingsRestoreResult
}
