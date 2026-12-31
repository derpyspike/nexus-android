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

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.content.res.AssetManager
import org.meshtastic.core.model.VoiceNote
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * FocalCodec at 25 codes per second (Luca Della Libera, Apache-2.0), exported to ONNX with 6-bit weights. The models
 * live in the APK's assets, where they compress to about 110 MB. They are not in the repository; see `guide/voice.md`
 * for how to make them.
 *
 * Not thread safe: callers run one operation at a time.
 */
internal class FocalCodec(private val context: Context) : AutoCloseable {
    private val environment by lazy { OrtEnvironment.getEnvironment().apply { setTelemetry(false) } }
    private var encoder: OrtSession? = null
    private var decoder: OrtSession? = null

    val available: Boolean by lazy {
        context.assets.list(FOLDER).orEmpty().toList().containsAll(listOf(ENCODER, DECODER))
    }

    /** Loading takes longer than encoding, so it is worth starting before the samples are there. */
    fun loadEncoder(): OrtSession = encoder ?: open("$FOLDER/$ENCODER").also { encoder = it }

    /** [samples] is 16 kHz mono in -1..1, at most [VoiceNote.MAX_SAMPLES] long. */
    fun encode(samples: FloatArray): VoiceNote {
        val session = loadEncoder()
        val shape = longArrayOf(1, samples.size.toLong())
        return OnnxTensor.createTensor(environment, FloatBuffer.wrap(samples), shape).use { input ->
            session.run(mapOf("sig" to input)).use { result ->
                val codes = (result[0] as OnnxTensor).longBuffer
                VoiceNote(List(minOf(codes.remaining(), VoiceNote.MAX_CODES)) { codes[it].toInt() })
            }
        }
    }

    fun decode(note: VoiceNote): FloatArray {
        val session = decoder ?: open("$FOLDER/$DECODER").also { decoder = it }
        val codes = LongArray(note.codes.size) { note.codes[it].toLong() }
        val shape = longArrayOf(1, codes.size.toLong())
        return OnnxTensor.createTensor(environment, LongBuffer.wrap(codes), shape).use { input ->
            session.run(mapOf("toks" to input)).use { result ->
                val signal = (result[0] as OnnxTensor).floatBuffer
                FloatArray(signal.remaining()).also(signal::get)
            }
        }
    }

    /** Gives the models' memory back; the next call loads them again. */
    override fun close() {
        encoder?.close()
        decoder?.close()
        encoder = null
        decoder = null
    }

    private fun open(asset: String): OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, MAX_THREADS))
        environment.createSession(read(asset), options)
    }

    /** Unpacks a model into native memory: it is far larger than an app's Java heap should hold. */
    private fun read(asset: String): ByteBuffer =
        context.assets.open(asset, AssetManager.ACCESS_STREAMING).use { stream ->
            // For an asset, available() is all that is left of it, unpacked.
            val model = ByteBuffer.allocateDirect(stream.available())
            val chunk = ByteArray(CHUNK_BYTES)
            while (true) {
                val count = stream.read(chunk)
                if (count < 0) break
                model.put(chunk, 0, count)
            }
            check(!model.hasRemaining()) { "$asset ends early" }
            model.apply { rewind() }
        }

    private companion object {
        const val FOLDER = "voice"
        const val ENCODER = "focalcodec_25hz_encoder.onnx"
        const val DECODER = "focalcodec_25hz_decoder.onnx"

        /** The fast cores of a phone; spreading over the slow ones too makes each step wait for them. */
        const val MAX_THREADS = 4
        const val CHUNK_BYTES = 1 shl 16
    }
}
