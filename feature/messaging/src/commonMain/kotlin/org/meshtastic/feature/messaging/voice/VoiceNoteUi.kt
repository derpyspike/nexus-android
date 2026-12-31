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
package org.meshtastic.feature.messaging.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import org.meshtastic.core.common.util.NumberFormatter
import org.meshtastic.core.model.ContactKey
import org.meshtastic.core.model.NodeAddress
import org.meshtastic.core.model.VoiceNote
import org.meshtastic.core.resources.Res
import org.meshtastic.core.resources.voice_note_encoding
import org.meshtastic.core.resources.voice_note_failed
import org.meshtastic.core.resources.voice_note_no_model
import org.meshtastic.core.resources.voice_note_play
import org.meshtastic.core.resources.voice_note_record
import org.meshtastic.core.resources.voice_note_recording
import org.meshtastic.core.resources.voice_note_stop
import org.meshtastic.core.ui.icon.MeshtasticIcons
import org.meshtastic.core.ui.icon.Mic
import org.meshtastic.core.ui.icon.PlayArrow
import org.meshtastic.core.ui.icon.Stop
import org.meshtastic.core.ui.util.rememberMicrophonePermissionState

private const val MILLIS_PER_SECOND = 1_000f

/** How far outside the button the finger has to go to cancel: beyond what a thumb drifts while talking. */
private val CANCEL_DISTANCE = 72.dp
private const val MAX_MILLIS = VoiceNote.MAX_SAMPLES * 1_000L / VoiceNote.SAMPLE_RATE

/** The platform's recorder, or null where voice notes cannot be made or played. */
@Composable
internal fun rememberVoiceNotes(): VoiceNotes? {
    val koin = getKoin()
    return remember(koin) { koin.getOrNull<VoiceNotes>()?.takeIf { it.available } }
}

/**
 * Whether a voice note may be sent to [contactKey]. The primary channel is the shared public one on most meshes, and a
 * full-length packet per note is too much airtime for it, so voice is left to private channels and direct messages.
 */
internal fun canSendVoiceTo(contactKey: String): Boolean {
    val key = ContactKey(contactKey)
    return !key.isRetired && !(key.addressString == NodeAddress.ID_BROADCAST && key.channel == 0)
}

/** Push to talk: records while held and sends on release. Sliding the finger well away from the button cancels. */
@Composable
internal fun VoiceRecordButton(voice: VoiceNotes, enabled: Boolean, onRecord: (VoiceNote) -> Unit) {
    val permission by rememberUpdatedState(rememberMicrophonePermissionState())
    val currentOnRecord by rememberUpdatedState(onRecord)
    val haptics = LocalHapticFeedback.current
    val state by voice.state.collectAsStateWithLifecycle()
    val recording = state.phase == VoicePhase.RECORDING

    fun start(): Boolean = when {
        voice.state.value.phase != VoicePhase.IDLE -> false

        !permission.isGranted -> {
            permission.request()
            false
        }

        else -> {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            voice.startRecording { currentOnRecord(it) }
            true
        }
    }

    val description = stringResource(Res.string.voice_note_record)
    val background = if (recording) MaterialTheme.colorScheme.primary else Color.Transparent
    Box(
        contentAlignment = Alignment.Center,
        modifier =
        Modifier.size(48.dp)
            .background(background, CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = description
                if (!enabled) disabled()
                // Screen readers cannot hold a button: one activation starts and the next one sends.
                onClick {
                    if (voice.state.value.phase == VoicePhase.RECORDING) {
                        voice.finishRecording()
                        true
                    } else {
                        enabled && start()
                    }
                }
            }
            .pointerInput(voice, enabled) {
                if (enabled) awaitEachGesture { holdToTalk(voice, ::start) }
            },
    ) {
        Icon(
            imageVector = MeshtasticIcons.Mic,
            contentDescription = null,
            tint =
            when {
                recording -> MaterialTheme.colorScheme.onPrimary
                enabled -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

private suspend fun AwaitPointerEventScope.holdToTalk(voice: VoiceNotes, start: () -> Boolean) {
    val down = awaitFirstDown()
    down.consume()
    if (!start()) return
    val margin = CANCEL_DISTANCE.toPx()
    val keep = Rect(-margin, -margin, size.width + margin, size.height + margin)
    var released = false
    try {
        var held = true
        while (held) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            change?.consume()
            val near = change != null && change.position in keep
            released = near && !change.pressed
            held = near && change.pressed
        }
    } finally {
        // Whatever else ends the press (the finger slid away, the system took the gesture) was not a "send".
        if (released) {
            voice.finishRecording()
        } else if (voice.state.value.phase == VoicePhase.RECORDING) {
            voice.cancelRecording()
        }
    }
}

/** Shown over the text box, which keeps the held button in its place, while a note is recorded and encoded. */
@Composable
internal fun VoiceRecordingBar(voice: VoiceNotes, state: VoiceNotesState, modifier: Modifier = Modifier) {
    // Leaving the conversation must not leave the microphone open, nor send what was being said.
    DisposableEffect(voice) { onDispose { voice.cancelRecording() } }
    val haptics = LocalHapticFeedback.current
    // The end of the recording is felt too: it also comes by itself, at the longest length.
    SideEffect(state.phase) {
        if (state.phase == VoicePhase.ENCODING) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.phase == VoicePhase.ENCODING) {
            Text(stringResource(Res.string.voice_note_encoding), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            Text(
                stringResource(
                    Res.string.voice_note_recording,
                    NumberFormatter.format(state.recordedMillis / MILLIS_PER_SECOND, 1),
                    NumberFormatter.format(MAX_MILLIS / MILLIS_PER_SECOND, 1),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            LinearProgressIndicator(
                progress = { state.recordedMillis.toFloat() / MAX_MILLIS },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** What went wrong with the last recording, if anything. */
@Composable
internal fun VoiceHint(state: VoiceNotesState, modifier: Modifier = Modifier) {
    if (!state.failed && !state.tooShort) return
    Text(
        stringResource(if (state.failed) Res.string.voice_note_failed else Res.string.voice_note_record),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The body of a message that is a voice note. */
@Composable
internal fun VoiceNoteBody(key: Long, note: VoiceNote, modifier: Modifier = Modifier) {
    val voice = rememberVoiceNotes()
    if (voice == null) {
        Column(modifier) {
            Text(note.label, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(Res.string.voice_note_no_model), style = MaterialTheme.typography.labelSmall)
        }
        return
    }
    val state by voice.state.collectAsStateWithLifecycle()
    val playing = state.playingKey == key
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            enabled = state.phase == VoicePhase.IDLE,
            onClick = { if (playing) voice.stopPlaying() else voice.play(key, note) },
        ) {
            Icon(
                imageVector = if (playing) MeshtasticIcons.Stop else MeshtasticIcons.PlayArrow,
                contentDescription =
                stringResource(if (playing) Res.string.voice_note_stop else Res.string.voice_note_play),
            )
        }
        Text(note.label, style = MaterialTheme.typography.bodyLarge)
        if (playing) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(16.dp), strokeWidth = 2.dp)
    }
}
