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
package org.meshtastic.core.network.service

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single

/** Where Jentastic's releases are listed for people. */
const val APP_RELEASES_PAGE = "https://github.com/derpyspike/nexus-android/releases"
private const val LATEST_RELEASE_URL = "https://api.github.com/repos/derpyspike/nexus-android/releases/latest"

/** A published release: its version (`2.8.524`) and the page that has its APKs. */
data class AppRelease(val version: String, val pageUrl: String)

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
)

private val releaseJson = Json { ignoreUnknownKeys = true }
private val VERSION = Regex("""\d+(?:\.\d+)+""")

/**
 * The dotted version inside [text], as numbers: `nexus-v2.8.524` and `2.8.524 (29323339) fdroid` both give 2, 8, 524.
 * Null when there is none, or a part does not fit an Int.
 */
fun appVersionNumbers(text: String): List<Int>? {
    val parts = VERSION.find(text)?.value?.split('.')?.map { it.toIntOrNull() } ?: return null
    return parts.filterNotNull().takeIf { it.size == parts.size }
}

/** Whether [candidate] is a later version than [installed]. False when either holds no version. */
fun isNewerAppVersion(candidate: String, installed: String): Boolean {
    val new = appVersionNumbers(candidate)
    val old = appVersionNumbers(installed)
    val firstDifference =
        if (new == null || old == null) {
            null
        } else {
            (0 until maxOf(new.size, old.size))
                .map { (new.getOrNull(it) ?: 0) - (old.getOrNull(it) ?: 0) }
                .firstOrNull { it != 0 }
        }
    return firstDifference != null && firstDifference > 0
}

/**
 * The release in GitHub's `releases/latest` answer, or null when it names no version. The page link is used only when
 * it points into Jentastic's own releases; anything else falls back to [APP_RELEASES_PAGE].
 */
fun parseAppRelease(body: String): AppRelease? {
    val release = runCatching { releaseJson.decodeFromString<GitHubRelease>(body) }.getOrNull()
    val version = release?.let { VERSION.find(it.tagName)?.value } ?: return null
    return AppRelease(version, release.htmlUrl.takeIf { it.startsWith("$APP_RELEASES_PAGE/") } ?: APP_RELEASES_PAGE)
}

/** Asks GitHub for Jentastic's newest published release. Called only when the user turned the check on or asked. */
@Single
class AppUpdateService(private val client: HttpClient) {
    /** The newest release, or null when GitHub could not be reached or answered something else. */
    @Suppress("TooGenericExceptionCaught") // Any transport failure means the same here: no answer.
    suspend fun latestRelease(): AppRelease? =
        try {
            val response = client.get(LATEST_RELEASE_URL)
            if (response.status.isSuccess()) parseAppRelease(response.bodyAsText()) else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
}
