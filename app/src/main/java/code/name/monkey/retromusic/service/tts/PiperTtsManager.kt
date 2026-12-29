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
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

class PiperTtsManager(
    private val context: Context,
    private val fallback: TtsEngine
) : TtsEngine {
    private val modelDir = File(context.filesDir, "piper")
    private val executor = Executors.newSingleThreadExecutor()
    private val lock = Any()
    private var nativeTts: OfflineTts? = null
    private var nativeFailed = false
    private var assetsCopied = false
    private var closed = false
    private var generation = 0L
    private var audioTrack: AudioTrack? = null

    init {
        modelDir.mkdirs()
        executor.execute {
            try {
                copyRequiredAssets()
            } catch (_: Exception) {
            } finally {
                synchronized(lock) { assetsCopied = true }
            }
            getNativeEngine()
        }
    }

    override val isReady: Boolean
        get() = synchronized(lock) { !closed && (nativeTts != null || fallback.isReady) }

    override val language: String?
        get() = synchronized(lock) { nativeTts?.lang() } ?: fallback.language

    override fun speak(text: String) {
        if (text.isBlank()) return
        val request = synchronized(lock) {
            if (closed) return
            ++generation
        }
        executor.execute {
            val native = getNativeEngine()
            if (native != null) {
                try {
                    val audio = native.generate(text = text, sid = 0, speed = 1.0f)
                    if (isCurrent(request)) playPcmAudio(audio.samples, audio.sampleRate, request)
                } catch (_: Throwable) {
                    if (isCurrent(request)) fallback.speak(text)
                }
            } else if (isCurrent(request)) {
                fallback.speak(text)
            }
        }
    }

    override fun stop() {
        val track = synchronized(lock) {
            ++generation
            audioTrack.also { audioTrack = null }
        }
        releaseTrack(track)
        fallback.stop()
    }

    override fun shutdown() {
        val track = synchronized(lock) {
            if (closed) return
            closed = true
            ++generation
            nativeTts?.release()
            nativeTts = null
            audioTrack.also { audioTrack = null }
        }
        releaseTrack(track)
        executor.shutdownNow()
        fallback.stop()
    }

    private fun getNativeEngine(): OfflineTts? = synchronized(lock) {
        if (closed || nativeFailed || !assetsCopied) return@synchronized null
        nativeTts?.let { return@synchronized it }
        try {
            val model = File(modelDir, "es_ES-davefx-medium.onnx")
            val tokens = File(modelDir, "tokens.txt")
            val dataDir = File(modelDir, "espeak-ng-data")
            if (!model.isFile || !tokens.isFile || !dataDir.isDirectory) {
                nativeFailed = true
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
            OfflineTts(context.assets, config).also { nativeTts = it }
        } catch (_: Throwable) {
            nativeFailed = true
            null
        }
    }

    private fun isCurrent(request: Long): Boolean = synchronized(lock) {
        !closed && generation == request
    }

    private fun playPcmAudio(samples: FloatArray, sampleRate: Int, request: Long) {
        if (samples.isEmpty() || sampleRate <= 0 || !isCurrent(request)) return
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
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
            .setBufferSizeInBytes(maxOf(minBuffer, samples.size * 4))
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
            var offset = 0
            while (offset < samples.size && isCurrent(request)) {
                val written = track.write(samples, offset, samples.size - offset, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
            }
            if (!isCurrent(request)) {
                releaseTrack(track)
                return
            }
            track.setNotificationMarkerPosition(samples.size)
            track.setPlaybackPositionUpdateListener(
                object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(track: AudioTrack) = releaseTrack(track)
                    override fun onPeriodicNotification(track: AudioTrack) = Unit
                },
                Handler(Looper.getMainLooper())
            )
            track.play()
        } catch (_: Throwable) {
            releaseTrack(track)
        }
    }

    private fun releaseTrack(track: AudioTrack?) {
        if (track == null) return
        synchronized(lock) {
            if (audioTrack === track) audioTrack = null
        }
        try {
            track.stop()
        } catch (_: Throwable) {
        }
        track.release()
    }

    private fun copyRequiredAssets() {
        copyAssetFile("piper/es_ES-davefx-medium.onnx", File(modelDir, "es_ES-davefx-medium.onnx"))
        copyAssetFile(
            "piper/es_ES-davefx-medium.onnx.json",
            File(modelDir, "es_ES-davefx-medium.onnx.json")
        )
        copyAssetFile("piper/tokens.txt", File(modelDir, "tokens.txt"))
        copyAssetDirectory("piper/espeak-ng-data", File(modelDir, "espeak-ng-data"))
    }

    private fun copyAssetDirectory(assetPath: String, destination: File) {
        destination.mkdirs()
        val children = context.assets.list(assetPath) ?: return
        for (name in children) {
            val childAsset = "$assetPath/$name"
            val childDestination = File(destination, name)
            val grandchildren = context.assets.list(childAsset)
            if (grandchildren != null && grandchildren.isNotEmpty()) {
                copyAssetDirectory(childAsset, childDestination)
            } else if (!childDestination.exists()) {
                copyAssetFile(childAsset, childDestination)
            }
        }
    }

    private fun copyAssetFile(assetPath: String, destination: File) {
        val temporary = File(destination.path + ".part")
        try {
            destination.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output) }
            }
            if (!temporary.renameTo(destination)) temporary.delete()
        } catch (_: Exception) {
            temporary.delete()
        }
    }
}
