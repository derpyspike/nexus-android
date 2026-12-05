/*
 * Copyright (c) 2026 Meshtastic LLC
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
/*
 * Modified by Jentastic contributors in 2026; the git history has the details.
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
package org.meshtastic.core.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import co.touchlab.kermit.Logger
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.model.RxSfTier
import org.meshtastic.core.model.service.TracerouteResponse
import org.meshtastic.core.repository.QuietTraceroutes
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.channel_traffic_decrypted
import org.meshtastic.core.resources.channel_traffic_named
import org.meshtastic.core.resources.coding_rate
import org.meshtastic.core.resources.frequency_error
import org.meshtastic.core.resources.okay
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr
import org.meshtastic.core.resources.traceroute
import org.meshtastic.core.resources.traceroute_response_channel
import org.meshtastic.core.resources.view_on_map
import org.meshtastic.core.ui.theme.StatusColors.StatusGreen
import org.meshtastic.core.ui.theme.StatusColors.StatusOrange
import org.meshtastic.core.ui.theme.StatusColors.StatusRed
import org.meshtastic.core.ui.theme.StatusColors.StatusYellow
import org.meshtastic.core.ui.util.LocalModemPreset
import org.meshtastic.core.ui.util.annotateTraceroute
import org.meshtastic.core.ui.util.rxSfTierLabel
import org.meshtastic.core.ui.util.toMessageRes
import org.meshtastic.core.ui.viewmodel.UIViewModel

private const val CODING_RATE_DISPLAY_OFFSET = 4

/**
 * Handles the display of the traceroute alert when a response is received. Consolidates the side effect logic from the
 * main application screens into common code.
 */
@Composable
fun TracerouteAlertHandler(
    uiViewModel: UIViewModel,
    onNavigateToMap: (destinationNodeNum: Int, requestId: Int, logUuid: String?) -> Unit,
) {
    val traceRouteResponse by uiViewModel.tracerouteResponse.collectAsStateWithLifecycle(null)
    var dismissedTracerouteRequestId by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val currentOnNavigateToMap by rememberUpdatedState(onNavigateToMap)
    val quietTraceroutes = koinInject<QuietTraceroutes>()

    LaunchedEffect(traceRouteResponse, dismissedTracerouteRequestId) {
        val response = traceRouteResponse
        if (response != null && response.destinationNodeNum == quietTraceroutes.target.value) {
            // A walk test's own replies are stored by its session; a dialog for each would bury the screen.
            uiViewModel.clearTracerouteResponse()
        } else if (response != null && response.requestId != dismissedTracerouteRequestId) {
            uiViewModel.showAlert(
                titleRes = Res.string.traceroute,
                composableMessage = { TracerouteAlertContent(response = response) },
                confirmTextRes = Res.string.view_on_map,
                onConfirm = {
                    val availability =
                        uiViewModel.tracerouteMapAvailability(
                            forwardRoute = response.forwardRoute,
                            returnRoute = response.returnRoute,
                        )
                    val errorRes = availability.toMessageRes()
                    if (errorRes == null) {
                        dismissedTracerouteRequestId = response.requestId
                        currentOnNavigateToMap(response.destinationNodeNum, response.requestId, response.logUuid)
                    } else {
                        uiViewModel.clearTracerouteResponse()
                        // Post the error alert after the current alert is dismissed to avoid
                        // the wrapping dismissAlert() in AlertManager immediately clearing it.
                        @Suppress("TooGenericExceptionCaught")
                        scope.launch {
                            try {
                                uiViewModel.showAlert(titleRes = Res.string.traceroute, messageRes = errorRes)
                            } catch (e: Exception) {
                                Logger.e(e) { "[TracerouteAlertHandler] Failed to show error alert" }
                            }
                        }
                    }
                },
                dismissTextRes = Res.string.okay,
                onDismiss = {
                    uiViewModel.clearTracerouteResponse()
                    dismissedTracerouteRequestId = null
                },
            )
        }
    }
}

@Composable
private fun TracerouteAlertContent(response: TracerouteResponse) {
    val colorScheme = MaterialTheme.colorScheme
    val otherSignalParts = buildList {
        response.snr?.let { add("${stringResource(Res.string.snr)} ${MetricFormatter.snr(it)}") }
        response.frequencyError?.let {
            add(stringResource(Res.string.frequency_error, MetricFormatter.frequencyError(it)))
        }
        response.codingRate?.let {
            add(stringResource(Res.string.coding_rate, it + CODING_RATE_DISPLAY_OFFSET))
        }
        RxSfTier.of(response.sfTier)?.let { add(rxSfTierLabel(it)) }
    }
    val rssiText = response.rssi?.let { "${stringResource(Res.string.rssi)} ${MetricFormatter.rssi(it)}" }
    val rssiColor = response.rssi?.let { rssiQuality(it).color.invoke() }
    val signalLine = buildAnnotatedString {
        if (rssiText != null && rssiColor != null) {
            withStyle(SpanStyle(color = rssiColor, fontWeight = FontWeight.Bold)) { append(rssiText) }
        }
        otherSignalParts.forEach { part ->
            if (length > 0) append(" · ")
            append(part)
        }
    }
    val channelLine =
        response.channel?.let { index ->
            val label =
                response.channelName?.let { stringResource(Res.string.channel_traffic_named, it, index) }
                    ?: stringResource(Res.string.channel_traffic_decrypted, index)
            stringResource(Res.string.traceroute_response_channel, label)
        }
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
            text =
            annotateTraceroute(
                response.message,
                statusGreen = colorScheme.StatusGreen,
                statusYellow = colorScheme.StatusYellow,
                statusOrange = colorScheme.StatusOrange,
                statusRed = colorScheme.StatusRed,
                modemPreset = LocalModemPreset.current,
            ),
        )
        if (signalLine.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(text = signalLine)
        }
        if (channelLine != null) {
            Spacer(Modifier.height(4.dp))
            Text(text = channelLine)
        }
    }
}
