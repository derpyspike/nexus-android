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

import android.Manifest
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single
import org.meshtastic.core.di.CoroutineDispatchers
import org.meshtastic.core.model.VoiceNote
import kotlin.math.abs
import kotlin.math.roundToInt

@Single(binds = [VoiceNotes::class])
class AndroidVoiceNotes(context: Context, private val dispatchers: CoroutineDispatchers) : VoiceNotes {
    private val codec = FocalCodec(context)
    private val codecLock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val _state = MutableStateFlow(VoiceNotesState())
    private var recording: Job? = null
    private var playback: Job? = null
    private var unload: Job? = null

    @Volatile private var stopRequested = false

    override val state = _state.asStateFlow()
    override val available: Boolean
        get() = codec.available

    @Suppress("MissingPermission") // The record button asks for it; a refusal ends in the failed state below.
    override fun startRecording(onReady: (VoiceNote) -> Unit) {
        if (recording?.isActive == true) return
        stopPlaying()
        stopRequested = false
        _state.value = VoiceNotesState(phase = VoicePhase.RECORDING)
        recording = launchGuarded {
            val loading = scope.async { withCodec { loadEncoder() } }
            val samples = record()
            if (samples.size < MIN_SAMPLES) {
                _state.value = VoiceNotesState(tooShort = true)
                return@launchGuarded
            }
            _state.update { it.copy(phase = VoicePhase.ENCODING) }
            loading.await()
            val note = withCodec { encode(levelled(samples)) }
            currentCoroutineContext().ensureActive()
            // Handed over before the bar goes: leaving the screen cancels a recording that is still active.
            withContext(dispatchers.main) { onReady(note) }
            _state.value = VoiceNotesState()
        }
    }

    override fun finishRecording() {
        stopRequested = true
    }

    override fun cancelRecording() {
        recording
            ?.takeIf { it.isActive }
            ?.let {
                it.cancel()
                _state.value = VoiceNotesState()
            }
    }

    override fun play(key: Long, note: VoiceNote) {
        playback?.cancel()
        _state.value = VoiceNotesState(playingKey = key)
        playback = launchGuarded {
            val signal = withCodec { decode(note) }
            currentCoroutineContext().ensureActive()
            emit(signal)
            _state.update { if (it.playingKey == key) it.copy(playingKey = null) else it }
        }
    }

    override fun stopPlaying() {
        playback?.cancel()
        _state.update { it.copy(playingKey = null) }
    }

    @Suppress("TooGenericExceptionCaught") // Audio and model errors have no common type; all end the same way.
    private fun launchGuarded(block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(e) { "Voice note failed" }
            _state.value = VoiceNotesState(failed = true)
        }
    }

    private suspend fun <T> withCodec(block: FocalCodec.() -> T): T {
        unload?.cancel()
        return codecLock
            .withLock { codec.block() }
            .also {
                // Loaded, the models take a few hundred megabytes; keep them only while notes are going back and forth.
                unload = scope.launch {
                    delay(UNLOAD_AFTER_MILLIS)
                    codecLock.withLock { codec.close() }
                }
            }
    }

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    private suspend fun record(): ShortArray {
        val minimum = AudioRecord.getMinBufferSize(VoiceNote.SAMPLE_RATE, CHANNEL_IN, AudioFormat.ENCODING_PCM_16BIT)
        val recorder =
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                VoiceNote.SAMPLE_RATE,
                CHANNEL_IN,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum, VoiceNote.SAMPLE_RATE),
            )
        try {
            check(recorder.state == AudioRecord.STATE_INITIALIZED) { "The microphone is not available" }
            recorder.startRecording()
            val samples = ShortArray(VoiceNote.MAX_SAMPLES)
            var filled = 0
            var end = samples.size
            while (filled < end) {
                currentCoroutineContext().ensureActive()
                if (stopRequested && end == samples.size) {
                    end = minOf(filled + RELEASE_SAMPLES, samples.size)
                    if (filled == end) break
                }
                val read = recorder.read(samples, filled, minOf(READ_SAMPLES, end - filled))
                check(read > 0) { "The microphone stopped: $read" }
                filled += read
                _state.update { it.copy(recordedMillis = (filled * MILLIS_PER_SECOND / VoiceNote.SAMPLE_RATE).toInt()) }
            }
            return samples.copyOf(filled)
        } finally {
            recorder.release()
        }
    }

    /** Raises a quiet voice to a level the codec was trained on; never lowers one. */
    private fun levelled(samples: ShortArray): FloatArray {
        val peak = samples.maxOf { abs(it.toInt()) }.coerceAtLeast(1)
        val gain = (TARGET_PEAK * Short.MAX_VALUE / peak).coerceIn(1f, MAX_GAIN)
        return FloatArray(samples.size) { samples[it] * gain / -Short.MIN_VALUE.toFloat() }
    }

    private suspend fun emit(signal: FloatArray) {
        val pcm = ShortArray(signal.size) { (signal[it].coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt().toShort() }
        val track =
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(VoiceNote.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * Short.SIZE_BYTES)
                .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            delay(pcm.size * MILLIS_PER_SECOND / VoiceNote.SAMPLE_RATE + TAIL_MILLIS)
        } finally {
            track.release()
        }
    }

    private companion object {
        const val CHANNEL_IN = AudioFormat.CHANNEL_IN_MONO
        const val MILLIS_PER_SECOND = 1_000L

        /** 80 ms at a time: often enough for the progress bar and the stop button. */
        const val READ_SAMPLES = 1_280

        /** Kept after the button is let go, which people do on the last syllable: 160 ms. */
        const val RELEASE_SAMPLES = 2 * READ_SAMPLES

        /** Under half a second is a tap, not speech. */
        const val MIN_SAMPLES = VoiceNote.SAMPLE_RATE / 2 + RELEASE_SAMPLES
        const val TARGET_PEAK = 0.7f
        const val MAX_GAIN = 8f
        const val TAIL_MILLIS = 150L
        const val UNLOAD_AFTER_MILLIS = 60_000L
    }
}
