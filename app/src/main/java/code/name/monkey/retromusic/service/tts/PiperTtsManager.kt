/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.util.Log
import code.name.monkey.retromusic.util.PreferenceUtil
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors

class PiperTtsManager(
    private val context: Context,
    private val fallback: TtsEngine
) : TtsEngine {
    private val modelDir = File(context.filesDir, "piper")
    private val assetCopier = PiperAssetCopier(
        object : PiperAssetProvider {
            override fun list(path: String): Array<String>? = context.assets.list(path)
            override fun open(path: String) = context.assets.open(path)
        },
        modelDir
    )
    private val executor = Executors.newSingleThreadExecutor()
    private val lock = Any()
    private var nativeTts: OfflineTts? = null
    @Volatile
    private var assetsCopied = false
    @Volatile
    private var closed = false
    @Volatile
    override var lastError: String? = null
        private set
    private var generation = 0L
    private var audioTrack: AudioTrack? = null

    init {
        modelDir.mkdirs()
        if (PreferenceUtil.djVoicePiperEnabled) executor.execute { ensureNativeEngine() }
    }

    override val isReady: Boolean
        get() = if (!PreferenceUtil.djVoicePiperEnabled) {
            fallback.isReady
        } else {
            synchronized(lock) { !closed && (nativeTts != null || fallback.isReady) }
        }

    override val language: String?
        get() = if (PreferenceUtil.djVoicePiperEnabled) {
            synchronized(lock) { nativeTts?.lang() } ?: fallback.language
        } else {
            fallback.language
        }

    override fun speak(text: String) {
        if (text.isBlank()) return
        if (!PreferenceUtil.djVoicePiperEnabled) {
            stop()
            fallback.speak(text)
            return
        }
        val request = synchronized(lock) {
            if (closed) return
            ++generation
        }
        try {
            executor.execute {
                val native = ensureNativeEngine()
                if (native != null) {
                    try {
                        val audio = native.generate(text = text, sid = 0, speed = 1.0f)
                        if (isCurrent(request)) playPcmAudio(audio.samples, audio.sampleRate, request, text)
                    } catch (e: Throwable) {
                        recordError("falló la síntesis nativa; se usa el TTS del sistema", e)
                        invalidateNativeEngine(native)
                        if (isCurrent(request)) fallback.speak(text)
                    }
                } else if (isCurrent(request)) {
                    fallback.speak(text)
                }
            }
        } catch (e: Exception) {
            recordError("no se pudo encolar la síntesis; se usa el TTS del sistema", e)
            if (isCurrent(request)) fallback.speak(text)
        }
    }

    /** Registra el fallo de forma visible (log con stacktrace + [lastError]) sin tragarlo. */
    private fun recordError(message: String, error: Throwable) {
        lastError = "$message (${error.javaClass.simpleName})"
        Log.e(TAG, "Piper: $message", error)
    }

    override fun stop() {
        val track = synchronized(lock) {
            ++generation
            audioTrack.also { audioTrack = null }
        }
        releaseTrack(track)
        runCatching { fallback.stop() }
    }

    override fun shutdown() {
        val (track, engine) = synchronized(lock) {
            if (closed) return
            closed = true
            ++generation
            val currentEngine = nativeTts
            nativeTts = null
            val currentTrack = audioTrack.also { audioTrack = null }
            currentTrack to currentEngine
        }
        runCatching { engine?.release() }
        releaseTrack(track)
        executor.shutdownNow()
        runCatching { fallback.stop() }
    }

    private fun ensureNativeEngine(): OfflineTts? {
        if (closed || !PreferenceUtil.djVoicePiperEnabled) return null
        synchronized(lock) { nativeTts?.let { return it } }
        if (!assetsCopied || !assetCopier.requiredAssetsArePresent()) {
            try {
                assetCopier.copyRequiredAssets()
                assetsCopied = true
            } catch (e: Exception) {
                // No es permanente: assetsCopied queda en false y el próximo speak reintenta.
                assetsCopied = false
                recordError("no se pudieron copiar los assets de Piper", e)
                return null
            }
        }
        return getNativeEngine()
    }

    private fun invalidateNativeEngine(engine: OfflineTts) {
        val released = synchronized(lock) {
            if (nativeTts === engine) {
                nativeTts = null
                true
            } else {
                false
            }
        }
        if (released) runCatching { engine.release() }
    }

    private fun getNativeEngine(): OfflineTts? = synchronized(lock) {
        if (closed || !assetsCopied) return@synchronized null
        nativeTts?.let { return@synchronized it }
        try {
            val model = File(modelDir, "es_ES-davefx-medium.onnx")
            val tokens = File(modelDir, "tokens.txt")
            val dataDir = File(modelDir, "espeak-ng-data")
            if (!model.isFile || !tokens.isFile || !dataDir.isDirectory) {
                assetsCopied = false
                return@synchronized null
            }
            val vits = OfflineTtsVitsModelConfig(
                model = model.absolutePath,
                tokens = tokens.absolutePath,
                dataDir = dataDir.absolutePath
            )
            val modelConfig = OfflineTtsModelConfig(
                vits = vits,
                numThreads = 2,
                debug = false
            )
            val config = OfflineTtsConfig(model = modelConfig)
            OfflineTts(null, config).also {
                nativeTts = it
                lastError = null
            }
        } catch (e: Throwable) {
            // nativeFailed no se recuerda como estado permanente: cada speak reintenta.
            recordError("no se pudo inicializar el motor nativo de Piper", e)
            null
        }
    }

    private fun isCurrent(request: Long): Boolean = synchronized(lock) {
        !closed && generation == request
    }

    private fun playPcmAudio(samples: FloatArray, sampleRate: Int, request: Long, text: String) {
        if (!isCurrent(request)) return
        if (!PiperAudioPlan.isPlayable(samples, sampleRate)) {
            recordError("el audio neuronal no es válido; se usa el TTS del sistema", IllegalArgumentException())
            fallback.speak(text)
            return
        }
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
        val chunkBytes = PiperAudioPlan.CHUNK_FRAMES * 4
        val bufferBytes = if (minBuffer > 0) maxOf(minBuffer, chunkBytes) else chunkBytes
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        synchronized(lock) {
            if (closed || generation != request) {
                track.release()
                return
            }
            audioTrack = track
        }
        try {
            track.setNotificationMarkerPosition(samples.size)
            track.setPlaybackPositionUpdateListener(
                object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(track: AudioTrack) = releaseTrack(track)
                    override fun onPeriodicNotification(track: AudioTrack) = Unit
                },
                Handler(Looper.getMainLooper())
            )
            track.play()
            var offset = 0
            while (offset < samples.size && isCurrent(request)) {
                val end = PiperAudioPlan.chunkEnd(offset, samples.size)
                val written = track.write(samples, offset, end - offset, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) throw IllegalStateException("AudioTrack no aceptó PCM")
                offset += written
            }
            if (!isCurrent(request)) releaseTrack(track)
        } catch (e: Throwable) {
            releaseTrack(track)
            if (isCurrent(request)) {
                recordError("no se pudo reproducir el audio neuronal; se usa el TTS del sistema", e)
                fallback.speak(text)
            }
        }
    }

    private fun releaseTrack(track: AudioTrack?) {
        if (track == null) return
        synchronized(lock) {
            if (audioTrack === track) audioTrack = null
        }
        runCatching { track.stop() }
        runCatching { track.release() }
    }

    private companion object {
        const val TAG = "PiperTtsManager"
    }
}
