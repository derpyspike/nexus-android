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
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdateServiceTest {
    private val page = "https://github.com/derpyspike/nexus-android/releases/tag/nexus-v2.8.524"

    @Test
    fun versionIsReadFromATagAndFromAnInstalledName() {
        assertEquals(listOf(2, 8, 524), appVersionNumbers("nexus-v2.8.524"))
        assertEquals(listOf(2, 8, 523), appVersionNumbers("2.8.523 (29323338) fdroid"))
        assertNull(appVersionNumbers("nightly"))
        assertNull(appVersionNumbers("v2.99999999999"))
    }

    @Test
    fun newerMeansALaterNumberNotALaterString() {
        assertTrue(isNewerAppVersion("nexus-v2.8.524", "2.8.523 (29323338) fdroid"))
        assertTrue(isNewerAppVersion("v2.10.0", "2.9.900"))
        assertTrue(isNewerAppVersion("2.8.523.1", "2.8.523"))
        assertFalse(isNewerAppVersion("v2.8.523", "2.8.523 (29323338) fdroid"))
        assertFalse(isNewerAppVersion("v2.8.99", "2.8.523"))
        assertFalse(isNewerAppVersion("latest", "2.8.523"))
        assertFalse(isNewerAppVersion("v2.8.524", "unknown"))
    }

    @Test
    fun releaseKeepsItsOwnPageOnlyInsideTheReleasesOfThisApp() {
        assertEquals(
            AppRelease("2.8.524", page),
            parseAppRelease("""{"tag_name":"nexus-v2.8.524","html_url":"$page","draft":false}"""),
        )
        assertEquals(
            AppRelease("2.8.524", APP_RELEASES_PAGE),
            parseAppRelease("""{"tag_name":"v2.8.524","html_url":"https://example.org/get"}"""),
        )
        assertNull(parseAppRelease("""{"message":"Not Found"}"""))
        assertNull(parseAppRelease("<html>rate limited</html>"))
    }

    @Test
    fun anAnswerFromGitHubBecomesARelease() = runTest {
        val client = HttpClient(MockEngine { respond("""{"tag_name":"nexus-v2.8.524","html_url":"$page"}""") })
        assertEquals(AppRelease("2.8.524", page), AppUpdateService(client).latestRelease())
    }

    @Test
    fun anErrorStatusOrNoNetworkGivesNoRelease() = runTest {
        val refused = HttpClient(MockEngine { respond("""{"tag_name":"v9.9.9"}""", HttpStatusCode.Forbidden) })
        assertNull(AppUpdateService(refused).latestRelease())
        val offline = HttpClient(MockEngine { throw IOException("offline") })
        assertNull(AppUpdateService(offline).latestRelease())
    }
}
