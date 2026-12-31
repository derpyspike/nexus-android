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

import kotlinx.coroutines.flow.StateFlow
import org.meshtastic.core.model.VoiceNote

/** Records and plays [VoiceNote]s. Only platforms with the voice codec register one. */
interface VoiceNotes {
    /** False when this build carries no codec models: nothing can be recorded or played. */
    val available: Boolean
    val state: StateFlow<VoiceNotesState>

    /** Records until [finishRecording], [cancelRecording] or [VoiceNote.MAX_SAMPLES]. */
    fun startRecording(onReady: (VoiceNote) -> Unit)

    /** Stops the recording and hands the encoded note to the callback given to [startRecording]. */
    fun finishRecording()

    fun cancelRecording()

    /** Plays [note]; [key] is the message it belongs to, so its bubble can show the progress. */
    fun play(key: Long, note: VoiceNote)

    fun stopPlaying()
}

data class VoiceNotesState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val recordedMillis: Int = 0,
    /** The message being decoded or played, or null. */
    val playingKey: Long? = null,
    val failed: Boolean = false,
    /** The last recording was too short to be meant: the button was tapped, not held. */
    val tooShort: Boolean = false,
)

enum class VoicePhase {
    IDLE,
    RECORDING,
    ENCODING,
}
