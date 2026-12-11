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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import org.meshtastic.core.common.BuildConfigProvider
import org.meshtastic.core.common.util.nowMillis
import org.meshtastic.core.network.service.AppRelease
import org.meshtastic.core.network.service.AppUpdateService
import org.meshtastic.core.network.service.appVersionNumbers
import org.meshtastic.core.network.service.isNewerAppVersion
import org.meshtastic.core.repository.AppUpdatePrefs
import org.meshtastic.core.repository.UiPrefs

/** How a check the user started by hand ended. */
sealed interface AppUpdateResult {
    data object Idle : AppUpdateResult

    data object Checking : AppUpdateResult

    data object UpToDate : AppUpdateResult

    data class Available(val release: AppRelease) : AppUpdateResult

    /** GitHub was not reached, or its answer named no version. */
    data object Failed : AppUpdateResult
}

private const val CHECK_INTERVAL_MILLIS = 24L * 60 * 60 * 1000

/** Whether an automatic check is due: turned on, and none succeeded in the last day. */
internal fun appUpdateCheckDue(prefs: AppUpdatePrefs, now: Long): Boolean =
    prefs.enabled && (now - prefs.lastCheckMillis >= CHECK_INTERVAL_MILLIS || prefs.lastCheckMillis > now)

/**
 * The app's check for a newer version of itself on GitHub. Nothing is fetched until the user turned the check on or
 * tapped "check now"; the automatic one runs at most once a day.
 */
@KoinViewModel
class AppUpdateViewModel(
    private val uiPrefs: UiPrefs,
    private val service: AppUpdateService,
    private val buildConfig: BuildConfigProvider,
) : ViewModel() {
    /** Null until the stored choice has been read. */
    val prefs: StateFlow<AppUpdatePrefs?> = uiPrefs.appUpdate

    /** The installed version as dotted numbers, or the full name when it has none. */
    val installedVersion: String =
        appVersionNumbers(buildConfig.versionName)?.joinToString(".") ?: buildConfig.versionName

    private val _result = MutableStateFlow<AppUpdateResult>(AppUpdateResult.Idle)
    val result: StateFlow<AppUpdateResult> = _result.asStateFlow()

    private val _offer = MutableStateFlow<AppRelease?>(null)

    /** A newer release the automatic check found and the user has not skipped. */
    val offer: StateFlow<AppRelease?> = _offer.asStateFlow()

    /** Also the answer to the one-time question: either value marks it as asked. */
    fun setEnabled(enabled: Boolean) = uiPrefs.updateAppUpdate { it.copy(asked = true, enabled = enabled) }

    /** Runs the daily check when it is due. Safe to call on every start. */
    fun checkIfDue() {
        viewModelScope.launch {
            val stored = uiPrefs.appUpdate.filterNotNull().first()
            if (appUpdateCheckDue(stored, nowMillis)) check()
        }
    }

    private suspend fun check() {
        val release = service.latestRelease() ?: return
        uiPrefs.updateAppUpdate { it.copy(lastCheckMillis = nowMillis) }
        val skipped = uiPrefs.appUpdate.value?.skippedVersion
        if (isNewerAppVersion(release.version, buildConfig.versionName) && release.version != skipped) {
            _offer.value = release
        }
    }

    /** A check the user asked for; a skipped version is still reported here. */
    fun checkNow() {
        if (_result.value == AppUpdateResult.Checking) return
        _result.value = AppUpdateResult.Checking
        viewModelScope.launch {
            val release = service.latestRelease()
            _result.value =
                when {
                    release == null -> AppUpdateResult.Failed
                    isNewerAppVersion(release.version, buildConfig.versionName) -> AppUpdateResult.Available(release)
                    else -> AppUpdateResult.UpToDate
                }
            if (release != null) uiPrefs.updateAppUpdate { it.copy(lastCheckMillis = nowMillis) }
        }
    }

    fun dismissOffer() {
        _offer.value = null
    }

    /** Stop offering this release; a later one is offered again. */
    fun skipOffer() {
        _offer.value?.let { release -> uiPrefs.updateAppUpdate { it.copy(skippedVersion = release.version) } }
        _offer.value = null
    }
}
