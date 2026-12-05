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
package org.meshtastic.desktop

import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.TimeUnit

/** App id niri reports for the Compose window (XWayland). */
private const val NIRI_APP_ID = "org-meshtastic-desktop-MainKt"
private const val COMMAND_TIMEOUT_SECONDS = 2L

/**
 * Brings the window to the front through niri's IPC.
 *
 * AWT's `toFront()`/`requestFocus()` is normally enough, but under niri + XWayland a raise request that arrives over
 * D-Bus (tray click) has no Wayland activation token, so the compositor ignores it and the window stays behind. Asking
 * niri directly focuses it as a user action. Guarded by [NIRI_SOCKET] and best-effort: on any other compositor the AWT
 * calls are all that happens.
 */
@Suppress("InjectDispatcher") // Top-level best-effort helper outside the DI graph; niri IPC is blocking.
internal suspend fun raiseWindowOnNiri() {
    if (System.getenv("NIRI_SOCKET").isNullOrBlank()) return
    withContext(Dispatchers.IO) {
        runCatching {
            val windows =
                ProcessBuilder("niri", "msg", "--json", "windows").redirectErrorStream(true).start().let { process ->
                    val output = process.inputStream.bufferedReader().readText()
                    process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    output
                }
            val id =
                Json.parseToJsonElement(windows)
                    .jsonArray
                    .map { it.jsonObject }
                    .firstOrNull { it["app_id"]?.jsonPrimitive?.content == NIRI_APP_ID }
                    ?.get("id")
                    ?.jsonPrimitive
                    ?.content ?: return@runCatching
            ProcessBuilder("niri", "msg", "action", "focus-window", "--id", id)
                .redirectErrorStream(true)
                .start()
                .waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
            .onFailure { error -> Logger.d(error) { "Could not focus the window through niri" } }
    }
}
