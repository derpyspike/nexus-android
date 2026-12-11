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
package org.meshtastic.feature.settings.update

import org.meshtastic.core.repository.AppUpdatePrefs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppUpdateCheckDueTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    @Test
    fun nothingIsDueWhileTheCheckIsOff() {
        assertFalse(appUpdateCheckDue(AppUpdatePrefs(asked = false, enabled = false), now))
        assertFalse(appUpdateCheckDue(AppUpdatePrefs(asked = true, enabled = false), now))
    }

    @Test
    fun dueWhenNeverCheckedOrADayHasPassed() {
        assertTrue(appUpdateCheckDue(AppUpdatePrefs(asked = true, enabled = true), now))
        assertTrue(appUpdateCheckDue(AppUpdatePrefs(asked = true, enabled = true, lastCheckMillis = now - day), now))
    }

    @Test
    fun notDueWithinTheSameDay() {
        val prefs = AppUpdatePrefs(asked = true, enabled = true, lastCheckMillis = now - day + 1)
        assertFalse(appUpdateCheckDue(prefs, now))
    }

    @Test
    fun aLastCheckInTheFutureDoesNotBlockTheCheckForever() {
        val prefs = AppUpdatePrefs(asked = true, enabled = true, lastCheckMillis = now + 10 * day)
        assertTrue(appUpdateCheckDue(prefs, now))
    }
}
