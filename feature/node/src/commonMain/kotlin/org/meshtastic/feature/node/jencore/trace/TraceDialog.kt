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
package org.meshtastic.feature.node.jencore.trace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.meshtastic.core.common.util.MetricFormatter
import org.meshtastic.core.model.MeshCoreHashNames
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.close
import org.meshtastic.core.resources.jencore_trace_copies
import org.meshtastic.core.resources.jencore_trace_done
import org.meshtastic.core.resources.jencore_trace_home
import org.meshtastic.core.resources.jencore_trace_hop_waiting
import org.meshtastic.core.resources.jencore_trace_no_answer
import org.meshtastic.core.resources.jencore_trace_not_sent
import org.meshtastic.core.resources.jencore_trace_retry
import org.meshtastic.core.resources.jencore_trace_title
import org.meshtastic.core.resources.jencore_trace_waiting
import org.meshtastic.core.resources.rssi
import org.meshtastic.core.resources.snr

/** The open trace: each hop with the SNR it heard the frame with, then how our radio heard the last copy. */
@Composable
fun TraceDialog(run: TraceRun, names: MeshCoreHashNames, onRetry: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.jencore_trace_title, run.title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = MAX_HEIGHT.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StateLine(run)
                run.hashes.forEachIndexed { index, hash ->
                    HopRow(label = "${index + 1}. ${names.label(hash.hex())}", snr = run.snrs.getOrNull(index))
                }
                if (run.state == TraceState.DONE) {
                    val signal =
                        listOfNotNull(
                            run.finalRssi?.let { "${stringResource(Res.string.rssi)} ${MetricFormatter.rssi(it)}" },
                            run.finalSnr?.let { "${stringResource(Res.string.snr)} ${MetricFormatter.snr(it)}" },
                        )
                    HopRow(label = stringResource(Res.string.jencore_trace_home), value = signal.joinToString(" · "))
                }
                if (run.copiesHeard > 0) {
                    Text(
                        text = stringResource(Res.string.jencore_trace_copies, run.copiesHeard),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            if (run.state != TraceState.WAITING) {
                TextButton(onClick = onRetry) { Text(stringResource(Res.string.jencore_trace_retry)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}

private const val MAX_HEIGHT = 420

@Composable
private fun StateLine(run: TraceRun) {
    val (text, error) =
        when (run.state) {
            TraceState.WAITING -> stringResource(Res.string.jencore_trace_waiting) to false
            TraceState.DONE -> stringResource(Res.string.jencore_trace_done, run.roundTripMillis ?: 0L) to false
            TraceState.NO_ANSWER -> stringResource(Res.string.jencore_trace_no_answer) to true
            TraceState.NOT_SENT -> stringResource(Res.string.jencore_trace_not_sent) to true
        }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun HopRow(label: String, snr: Float?) {
    HopRow(label = label, value = snr?.let { MetricFormatter.snr(it) })
}

@Composable
private fun HopRow(label: String, value: String?) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
        Text(
            text = value ?: stringResource(Res.string.jencore_trace_hop_waiting),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (value != null) FontWeight.Bold else FontWeight.Normal,
            color = if (value != null) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
