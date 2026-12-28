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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/**
 * DJ-V-B / DJ-V-STT — Motor de síntesis de voz offline con Piper + sherpa-onnx.
 *
 * Integración 100% offline para el Poco X4 Pro y dispositivos ARM64.
 *
 * Requisitos (ya incluidos en /public/projects/TagFlow/Síntesis de Voz/):
 *  1. Librería nativa: sherpa-onnx-vX.X.X.aar (descargar de GitHub releases)
 *  2. Modelo de voz: .onnx (ej: es_ES-lider-mejor_mos-medium.onnx)
 *  3. Vocabulario: tokens.txt
 *  4. Datos de espeak-ng: carpeta espeak-ng-data/
 *
 * Archivos ya copiados a app/src/main/assets/piper/:
 *  - es_ES-lider-mejor_mos-medium.onnx
 *  - es_ES-homero-mejor_mos-medium.onnx
 *  - es_ES-lider-mejor_mos-medium.onnx.json
 *  - es_ES-homero-mejor_mos-medium.onnx.json
 *
 * Cuando se agregue el .aar de sherpa-onnx a app/libs/, descomentar la sección
 * "IMPLEMENTACIÓN SHERPA-ONNX" y este motor funcionará 100% offline.
 *
 * Mientras tanto, se usa AndroidTtsEngine como motor funcional inmediato.
 */
class PiperTtsManager(
    private val context: Context,
    private val fallback: TtsEngine
) : TtsEngine {

    private val modelDir = File(context.filesDir, "piper")
    private val engine: TtsEngine

    init {
        modelDir.mkdirs()
        copyAssetsToFilesDir()

        // IMPLEMENTACIÓN SHERPA-ONNX (descomentar al agregar .aar):
        /*
        try {
            val baseDir = "${modelDir.absolutePath}"
            val vitsConfig = OfflineTtsVitsModelConfig(
                model = "$baseDir/es_ES-lider-mejor_mos-medium.onnx",
                tokens = "$baseDir/tokens.txt",
                dataDir = "$baseDir/espeak-ng-data",
            )
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = vitsConfig,
                    numThreads = 2,
                    debug = false
                )
            )
            val sherpaTts = OfflineTts(config = config)
            engine = object : TtsEngine {
                override val isReady: Boolean = true
                override val language: String? = "es-ES"
                override fun speak(text: String) {
                    withContext(Dispatchers.Default) {
                        val audio = sherpaTts.generate(text = text, sid = 0, speed = 1.0f)
                        playPcmAudio(audio.samples, audio.sampleRate)
                    }
                }
                override fun stop() = Unit
                override fun shutdown() = sherpaTts.release()
            }
        } catch (e: Throwable) {
            engine = fallback
        }
        */
        engine = fallback
    }

    override val isReady: Boolean
        get() = engine.isReady

    override val language: String?
        get() = engine.language

    override fun speak(text: String) {
        engine.speak(text)
    }

    override fun stop() {
        engine.stop()
    }

    override fun shutdown() {
        engine.shutdown()
    }

    /** Copia los modelos desde assets/ al almacenamiento interno (solo primera vez). */
    private fun copyAssetsToFilesDir() {
        val assets = context.assets
        val files = assets.list("piper") ?: emptyArray()
        for (fileName in files) {
            val dest = File(modelDir, fileName)
            if (dest.exists()) continue
            try {
                assets.open("piper/$fileName").use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                }
            } catch (_: Exception) {
                // Si falla la copia, el motor de fallback seguirá funcionando.
            }
        }
    }

    private fun playPcmAudio(samples: FloatArray, sampleRate: Int) {
        val minBufferSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
        val audioTrack = AudioTrack.Builder()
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
            .setBufferSizeInBytes(maxOf(minBufferSize, samples.size * 4))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        audioTrack.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        audioTrack.play()
        audioTrack.release()
    }
}

/** Módulo de Koin para registrar PiperTtsManager como single. */
fun piperTtsModule = org.koin.dsl.module {
    single { AndroidTtsEngine(androidContext()) } bind TtsEngine::class
    single { PiperTtsManager(androidContext(), get()) }
}
