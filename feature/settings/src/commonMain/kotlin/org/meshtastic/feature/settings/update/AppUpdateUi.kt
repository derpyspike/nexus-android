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

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.app_update_ask_no
import org.meshtastic.core.resources.app_update_ask_text
import org.meshtastic.core.resources.app_update_ask_title
import org.meshtastic.core.resources.app_update_ask_yes
import org.meshtastic.core.resources.app_update_available_text
import org.meshtastic.core.resources.app_update_available_title
import org.meshtastic.core.resources.app_update_check_now
import org.meshtastic.core.resources.app_update_checking
import org.meshtastic.core.resources.app_update_failed
import org.meshtastic.core.resources.app_update_installed
import org.meshtastic.core.resources.app_update_later
import org.meshtastic.core.resources.app_update_open
import org.meshtastic.core.resources.app_update_row_available
import org.meshtastic.core.resources.app_update_setting
import org.meshtastic.core.resources.app_update_setting_summary
import org.meshtastic.core.resources.app_update_skip
import org.meshtastic.core.resources.app_update_up_to_date
import org.meshtastic.core.ui.component.ListItem
import org.meshtastic.core.ui.component.MeshtasticDialog
import org.meshtastic.core.ui.component.SwitchPreference

/**
 * The update check's two popups, for the app's main screen: the one-time question whether to check at all, and, once
 * the check is on, the note that a newer release exists. Nothing is fetched before the question is answered with yes.
 */
@Composable
fun AppUpdatePrompt(viewModel: AppUpdateViewModel = koinViewModel()) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val offer by viewModel.offer.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val stored = prefs ?: return

    LaunchedEffect(stored.enabled) { if (stored.enabled) viewModel.checkIfDue() }

    val release = offer
    if (!stored.asked) {
        MeshtasticDialog(
            titleRes = Res.string.app_update_ask_title,
            messageRes = Res.string.app_update_ask_text,
            confirmTextRes = Res.string.app_update_ask_yes,
            onConfirm = { viewModel.setEnabled(true) },
            dismissTextRes = Res.string.app_update_ask_no,
            onDismiss = { viewModel.setEnabled(false) },
            dismissable = false,
        )
    } else if (release != null) {
        MeshtasticDialog(
            title = stringResource(Res.string.app_update_available_title, release.version),
            message = stringResource(Res.string.app_update_available_text, viewModel.installedVersion),
            onDismiss = viewModel::dismissOffer,
            choices =
            mapOf(
                stringResource(Res.string.app_update_open) to
                    {
                        uriHandler.openUri(release.pageUrl)
                        viewModel.dismissOffer()
                    },
                stringResource(Res.string.app_update_later) to viewModel::dismissOffer,
                stringResource(Res.string.app_update_skip) to viewModel::skipOffer,
            ),
        )
    }
}

/** The settings rows: the automatic check's switch, and a check on demand that shows what it found. */
@Composable
fun AppUpdateSetting(modifier: Modifier = Modifier, viewModel: AppUpdateViewModel = koinViewModel()) {
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val found = (result as? AppUpdateResult.Available)?.release

    Column(modifier = modifier) {
        SwitchPreference(
            title = stringResource(Res.string.app_update_setting),
            summary = stringResource(Res.string.app_update_setting_summary),
            checked = prefs?.enabled == true,
            enabled = prefs != null,
            onCheckedChange = viewModel::setEnabled,
        )
        ListItem(
            text = stringResource(Res.string.app_update_check_now),
            supportingText =
            when (result) {
                AppUpdateResult.Idle -> stringResource(Res.string.app_update_installed, viewModel.installedVersion)

                AppUpdateResult.Checking -> stringResource(Res.string.app_update_checking)

                AppUpdateResult.UpToDate ->
                    stringResource(Res.string.app_update_up_to_date, viewModel.installedVersion)

                AppUpdateResult.Failed -> stringResource(Res.string.app_update_failed)

                is AppUpdateResult.Available ->
                    stringResource(Res.string.app_update_row_available, found?.version.orEmpty())
            },
            enabled = result != AppUpdateResult.Checking,
            onClick = { if (found != null) uriHandler.openUri(found.pageUrl) else viewModel.checkNow() },
        )
    }
}
