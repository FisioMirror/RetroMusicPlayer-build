package code.name.monkey.retromusic.service.scene

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import code.name.monkey.retromusic.service.djia.SilenceDetector
import code.name.monkey.retromusic.service.identify.AudioTagService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/**
 * C3 — Detector de escena sonora ambiente.
 *
 * Detecta la escena sonora actual (silencio, voz, música, ruido de calle, interior)
 * capturando ráfagas cortas del micrófono y clasificándolas con YAMNet (MediaPipe,
 * 100% offline) o con un fallback heurístico ([SilenceDetector]).
 *
 * Seguridad por diseño:
 *  - Opt-in: [sceneAmbientEnabled] en PreferenceUtil; default OFF.
 *  - Nunca escucha de forma continua: ráfagas de [windowMs] cada [intervalMs].
 *  - Pausa automática en fondo de app (llamar a [pause]/[resume] desde el lifecycle).
 *  - Requiere permiso RECORD_AUDIO en runtime (ya declarado en el manifest).
 *  - Si MediaPipe no carga (API < 28 o UnsatisfiedLinkError), cae al heurístico puro.
 */
interface AmbientSceneDetector {

    fun start(context: Context, listener: SceneListener): Unit
    fun stop(): Unit
    fun pause(): Unit
    fun resume(): Unit

    val isEnabled: Boolean
    val isListening: Boolean

    /** Último análisis disponible (frío, se re-emite al colectar). */
    val analyses: kotlinx.coroutines.flow.Flow<SceneAnalysis>
}

interface SceneListener {
    fun onSceneChanged(analysis: SceneAnalysis)
}

/**
 * Implementación por defecto de [AmbientSceneDetector].
 *
 * Usa MediaPipe Tasks Audio (YAMNet) cuando está disponible (API >= 28 y modelo
 * descargado), con fallback a [SilenceDetector] para detectar silencio vs sonido.
 */
class MediaPipeAmbientSceneDetector(
    private val config: SceneConfig,
    private val playbackProjection: MediaProjection? = null
) : AmbientSceneDetector {

    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private var audioRecord: AudioRecord? = null
    private var listening = false
    private var paused = false

    private val listenerHolder = java.util.concurrent.atomic.AtomicReference<SceneListener?>(null)

    override val isEnabled: Boolean
        get() = config.enabled

    override val isListening: Boolean
        get() = listening && !paused

    override val analyses: kotlinx.coroutines.flow.Flow<SceneAnalysis>
        get() = _analyses

    private val _analyses = kotlinx.coroutines.flow.MutableSharedFlow<SceneAnalysis>(replay = 1, extraBufferCapacity = 2)

    override fun start(context: Context, listener: SceneListener) {
        stop() // evitar doble arranque
        listenerHolder.set(listener)
        listening = true
        paused = false
        scope.launch { captureLoop(context) }
    }

    override fun stop() {
        listening = false
        paused = false
        listenerHolder.set(null)
        val record = audioRecord
        audioRecord = null
        try {
            record?.stop()
        } catch (_: IllegalStateException) {
        }
        record?.release()
    }

    override fun pause() { paused = true }
    override fun resume() { paused = false }

    private suspend fun captureLoop(context: Context) {
        val sampleRate = config.sampleRateHz
        val frameMs = config.windowMs.coerceAtLeast(100)
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufferSize = maxOf(minBuffer.toLong(), sampleRate * frameMs / 1000 * 2).toInt()

        while (listening) {
            if (!paused) {
                val analysis = try {
                    captureAndClassify(context, sampleRate, bufferSize, frameMs)
                } catch (e: Exception) {
                    SceneAnalysis(AudioScene.UNKNOWN, 0f, -120f, System.currentTimeMillis())
                }
                _analyses.tryEmit(analysis)
                listenerHolder.get()?.let { it.onSceneChanged(analysis) }
            }
            delay(config.intervalMs.coerceAtLeast(frameMs))
        }
    }

    private suspend fun captureAndClassify(
        context: Context,
        sampleRate: Int,
        bufferSize: Int,
        frameMs: Long
    ): SceneAnalysis {
        val now = System.currentTimeMillis()

        // Abre AudioRecord por ráfaga (no mantiene el micrófono abierto continuo).
        val record = createAudioRecord(context, sampleRate, bufferSize)
        audioRecord = record

        val samples = ShortArray((sampleRate * frameMs / 1000).toInt())
        var read = 0
        try {
            record.startRecording()
            while (read < samples.size && listening) {
                val count = record.read(samples, read, samples.size - read)
                if (count <= 0) break
                read += count
            }
        } finally {
            if (audioRecord === record) audioRecord = null
            try {
                record.stop()
            } catch (_: IllegalStateException) {
            }
            record.release()
        }

        val validSamples = samples.copyOf(read.coerceAtLeast(0).coerceAtMost(samples.size))
        if (validSamples.isEmpty()) {
            return SceneAnalysis(AudioScene.UNKNOWN, 0f, -120f, now)
        }

        // RMS del entorno (dBFS) para heurística y para el análisis.
        val rmsDb = rmsDb(validSamples)

        // 1) Intento MediaPipe + YAMNet (API >= 28).
        val sceneFromMp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val tmp = File(context.cacheDir, "scene_${now}.wav")
                writeWav16kMono(tmp, validSamples, sampleRate)
                val result = AudioTagService.classify(tmp)
                tmp.delete()
                if (result.available && result.labels.isNotEmpty()) {
                    classifyYamnetLabels(result.labels, rmsDb)
                } else null
            } catch (_: Exception) {
                null
            }
        } else null

        // 2) Fallback heurístico: SilenceDetector para silencio vs sonido.
        val scene = sceneFromMp ?: classifyHeuristic(rmsDb)

        return SceneAnalysis(scene, confidenceFor(scene, rmsDb), rmsDb, now)
    }

    private fun createAudioRecord(
        context: Context,
        sampleRate: Int,
        bufferSize: Int
    ): AudioRecord {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("RECORD_AUDIO permission not granted")
        }
        val projection = playbackProjection
        if (projection == null) {
            return AudioRecord(
                MediaRecorder.AudioSource.DEFAULT,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            throw UnsupportedOperationException("Playback capture requires Android 10")
        }
        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        val builder = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSize)
            .setAudioPlaybackCaptureConfig(captureConfig)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setContext(context)
        }
        return builder.build()
    }

    private fun rmsDb(samples: ShortArray): Float {
        if (samples.isEmpty()) return -120f
        var sum = 0.0
        for (s in samples) sum += (s.toDouble() / 32768.0) * (s.toDouble() / 32768.0)
        val rms = Math.sqrt(sum / samples.size)
        return (20.0 * Math.log10(rms.coerceAtLeast(1e-6))).toFloat().coerceIn(-120f, 0f)
    }

    /** Mapea las etiquetas de YAMNet (AudioSet) a [AudioScene]. */
    private fun classifyYamnetLabels(labels: List<AudioTagService.AudioLabel>, rmsDb: Float): AudioScene? {
        val top = labels.maxByOrNull { it.score } ?: return null
        val name = top.name.lowercase()
        val score = top.score

        when {
            name.contains("silence") || name.contains("quiet") -> return AudioScene.SILENCE
            name.contains("speech") || name.contains("voice") || name.contains("conversation") -> return AudioScene.VOICE
            name.contains("music") || name.contains("singing") || name.contains("instrument") -> return AudioScene.MUSIC
            name.contains("traffic") || name.contains("car") || name.contains("horn") || name.contains("siren") ||
                name.contains("engine") || name.contains("horn") -> return AudioScene.STREET_NOISE
            name.contains("indoor") || name.contains("room") || name.contains("reverb") -> return AudioScene.INDOOR_LOW
            else -> {
                // Si el RMS es muy bajo, es silencio aunque YAMNet diga otra cosa.
                if (rmsDb < -55f) return AudioScene.SILENCE
                // Por defecto, sonido ambiente genérico: interior bajo ruido.
                return AudioScene.INDOOR_LOW
            }
        }
    }

    /** Fallback heurístico puro (sin MediaPipe): clasifica solo por RMS/dBFS. */
    private fun classifyHeuristic(rmsDb: Float): AudioScene {
        return when {
            rmsDb < -55f -> AudioScene.SILENCE
            rmsDb < -40f -> AudioScene.INDOOR_LOW
            else -> AudioScene.VOICE // sonido detectado sin clasificar: asumir voz como conservador (aténua un poco)
        }
    }

    private fun confidenceFor(scene: AudioScene, rmsDb: Float): Float {
        return when {
            scene == AudioScene.UNKNOWN -> 0f
            scene == AudioScene.SILENCE && rmsDb < -55f -> 0.9f
            scene == AudioScene.SILENCE -> 0.6f
            else -> 0.7f // YAMNet da score; aquí usamos una estimación conservadora
        }
    }

    private fun writeWav16kMono(file: File, pcm: ShortArray, sampleRate: Int) {
        file.outputStream().use { out ->
            // Cabecera WAV mínima (44 bytes) para que MediaExtractor/AudioTagService la lea.
            val byteRate = sampleRate * 2
            val dataSize = pcm.size * 2
            out.write("RIFF".toByteArray())
            out.write(intToBytes(36 + dataSize))
            out.write("WAVE".toByteArray())
            out.write("fmt ".toByteArray())
            out.write(intToBytes(16)) // subchunk1Size
            out.write(shortToBytes(1)) // audioFormat = PCM
            out.write(shortToBytes(1)) // numChannels = 1
            out.write(intToBytes(sampleRate))
            out.write(intToBytes(byteRate))
            out.write(shortToBytes(2)) // blockAlign
            out.write(shortToBytes(16)) // bitsPerSample
            out.write("data".toByteArray())
            out.write(intToBytes(dataSize))
            for (s in pcm) {
                out.write(shortToBytes(s))
            }
        }
    }

    private fun intToBytes(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )

    private fun shortToBytes(v: Short): ByteArray = byteArrayOf(
        (v.toInt() and 0xFF).toByte(),
        ((v.toInt() shr 8) and 0xFF).toByte()
    )
}
