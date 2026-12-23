/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import code.name.monkey.retromusic.network.ElevenLabsService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.ResponseBody
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * DJ-V-C — Síntesis y reproducción de voz neuronal mediante ElevenLabs.
 *
 * Diseño:
 * - [speak] hace POST al TTS de ElevenLabs, recibe los bytes MP3 y los reproduce con
 *   un [MediaPlayer] efímero dedicado (superpuesto a la música principal, nunca la
 *   interrumpe). Libera el [MediaPlayer] al terminar.
 * - Devuelve `false` en cualquier fallo (clave ausente, red, error de API) para que
 *   el llamador caiga en el TTS del sistema.
 * - Cachea el audio generado por (texto, voiceId) en disco bajo
 *   `filesDir/dj_voice_cache` con tope de entradas y TTL, para no gastar cuota de API
 *   al repetir la misma nota del DJ.
 */
class DjVoiceElevenLabs(private val service: ElevenLabsService) {

    companion object {
        /** Voz premade por defecto cuando el usuario no configura un Voice ID. */
        internal const val DEFAULT_VOICE_ID = "CwhRBWXzGAHq8TQ4Fs17"

        /** Formato de salida solicitado a ElevenLabs. */
        private const val OUTPUT_FORMAT = "mp3_44100_128"

        /** Tope de entradas en caché de disco. */
        internal const val MAX_CACHE_ENTRIES = 50

        /** TTL de entradas de caché: 7 días. */
        internal const val CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000

        /** Timeout de reproducción con MediaPlayer. */
        private const val PLAY_TIMEOUT_MS = 10_000L
    }

    /**
     * Sintetiza [text] con ElevenLabs y lo reproduce. Devuelve true si se reprodujo,
     * false si falló en cualquier punto (clave, red, caché, reproducción).
     */
    suspend fun speak(
        context: Context,
        text: String,
        voiceId: String,
        apiKey: String
    ): Boolean {
        if (text.isBlank() || apiKey.isBlank()) return false

        val finalVoiceId = voiceId.takeIf { it.isNotBlank() } ?: DEFAULT_VOICE_ID
        val cacheDir = File(context.filesDir, "dj_voice_cache").apply { mkdirs() }

        // 1. Intenta servir desde caché de disco.
        val cacheFile = cacheFileFor(cacheDir, text, finalVoiceId)
        val cached = withContext(Dispatchers.IO) {
            cacheFile.exists() && !isExpired(cacheFile)
        }
        if (cached) {
            return playMp3File(context, cacheFile)
        }

        // 2. No hay caché válida: pedir a la API de ElevenLabs.
        val mp3Bytes = withContext(Dispatchers.IO) {
            fetchMp3(service, apiKey, finalVoiceId, text)
        } ?: return false

        // 3. Guarda en caché (disco, acotado).
        withContext(Dispatchers.IO) {
            saveToCache(cacheDir, text, finalVoiceId, mp3Bytes)
            evictIfOverLimit(cacheDir)
        }

        // 4. Reproduce (MediaPlayer en Main con timeout acotado).
        return playMp3Bytes(context, mp3Bytes)
    }

    // ─── Caché de disco ───

    internal fun cacheFileFor(cacheDir: File, text: String, voiceId: String): File {
        val hash = sha256("$text|$voiceId")
        return File(cacheDir, "$hash.mp3")
    }

    internal fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    internal fun isExpired(file: File): Boolean {
        return System.currentTimeMillis() - file.lastModified() > CACHE_TTL_MS
    }

    internal fun saveToCache(cacheDir: File, text: String, voiceId: String, bytes: ByteArray) {
        val hash = sha256("$text|$voiceId")
        File(cacheDir, "$hash.mp3").outputStream().use { it.write(bytes) }
    }

    /** Si hay más de [MAX_CACHE_ENTRIES] archivos MP3, borra los más antiguos. */
    internal fun evictIfOverLimit(cacheDir: File) {
        val files: List<File> = cacheDir.listFiles { f -> f.name.endsWith(".mp3") }?.toList() ?: emptyList()
        if (files.size <= MAX_CACHE_ENTRIES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_CACHE_ENTRIES)
            .forEach { it.delete() }
    }

    // ─── Descarga de MP3 ───

    private suspend fun fetchMp3(
        service: ElevenLabsService,
        apiKey: String,
        voiceId: String,
        text: String
    ): ByteArray? {
        return withContext(Dispatchers.IO) {
            try {
                val response: retrofit2.Response<ResponseBody> = service.synthesize(
                    apiKey = apiKey,
                    voiceId = voiceId,
                    outputFormat = OUTPUT_FORMAT,
                    request = code.name.monkey.retromusic.network.ElevenLabsTtsRequest(text = text)
                )
                if (!response.isSuccessful) return@withContext null
                val body = response.body() ?: return@withContext null
                body.bytes()
            } catch (e: Exception) {
                null
            }
        }
    }

    // ─── Reproducción con MediaPlayer efímero ───

    /**
     * Reproduce un archivo MP3 local con un [MediaPlayer] dedicado. No toca la cola
     * de [code.name.monkey.retromusic.helper.MusicPlayerRemote]; la música principal
     * sigue sonando y esta voz se superpone.
     */
    private suspend fun playMp3File(context: Context, file: File): Boolean {
        return withContext(Dispatchers.Main) {
            playMp3Source(context) {
                setDataSource(file.absolutePath)
            }
        }
    }

    private suspend fun playMp3Bytes(context: Context, bytes: ByteArray): Boolean {
        return withContext(Dispatchers.Main) {
            // Escribe a un archivo temporal y reproduce desde ahí.
            val tempFile = File(context.cacheDir, "elevenlabs_${System.currentTimeMillis()}.mp3")
            tempFile.outputStream().use { it.write(bytes) }
            val result = playMp3Source(context) {
                setDataSource(tempFile.absolutePath)
            }
            tempFile.delete()
            result
        }
    }

    private suspend fun playMp3Source(
        context: Context,
        setup: MediaPlayer.() -> Unit
    ): Boolean =
        withTimeoutOrNull(PLAY_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                }
                mp.setOnPreparedListener { prepared ->
                    prepared.start()
                    continuation.resumeWith(Result.success(true))
                }
                mp.setOnCompletionListener { completed ->
                    completed.release()
                }
                mp.setOnErrorListener { _, _, _ ->
                    continuation.resumeWith(Result.success(false))
                    true
                }
                continuation.invokeOnCancellation {
                    mp.release()
                }
                try {
                    setup(mp)
                    mp.prepareAsync()
                } catch (e: Exception) {
                    mp.release()
                    continuation.resumeWith(Result.success(false))
                }
            }
        } ?: false
}
