package code.name.monkey.retromusic.service.djia

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Analizador DSP puro (sin imports de Android).
 *
 * Estima BPM (autocorrelación de la envolvente de energía), loudness en dBFS y energía
 * a partir de PCM 16-bit little-endian o un ShortArray de muestras mono.
 *
 * Convenciones:
 *  - PCM 16-bit little-endian, canales entrelazados.
 *  - loudnessDb en dBFS, clamp [-60, 0].
 *  - energy en [0, 1] (aprox: -36 dB -> 0, -6 dB -> 1).
 *  - bpm = -1 cuando no se puede estimar (demasiado silencio o sin onsets).
 */
object AudioDspAnalyzer {

    data class Result(
        val bpm: Int,            // -1 si no se pudo estimar
        val loudnessDb: Float,   // dBFS, clamp -60f..0f
        val energy: Float,       // 0..1
        val durationMs: Long,
        val sampleRate: Int
    )

    private const val FRAME_SIZE: Int = 1024
    private const val HOP_SIZE: Int = 512
    private const val MIN_RMS_FOR_BPM: Double = 1e-4
    private const val DB_ENERGY_MIN: Float = -36f
    private const val DB_ENERGY_MAX: Float = -6f

    /** Analiza PCM 16-bit little-endian con `channels` canales entrelazados. */
    fun analyzePcm16(pcm: ByteArray, sampleRate: Int, channels: Int = 1): Result {
        if (sampleRate <= 0 || pcm.isEmpty() || channels <= 0) {
            return Result(-1, -60f, 0f, 0L, max(0, sampleRate))
        }
        val totalSamples = pcm.size / 2
        val sampleCount = totalSamples / channels
        if (sampleCount == 0) {
            return Result(-1, -60f, 0f, 0L, max(0, sampleRate))
        }
        val samples = ShortArray(sampleCount)
        var idx = 0
        var c = 0
        while (c < sampleCount) {
            var sum = 0
            var ch = 0
            while (ch < channels) {
                val lo = pcm[idx].toInt() and 0xFF
                val hi = pcm[idx + 1].toInt()
                sum += lo or (hi shl 8)
                idx += 2
                ch++
            }
            // Promedio de canales -> mono, con conversión a signed 16-bit.
            samples[c] = (sum / channels).toShort()
            c++
        }
        return analyzeSamples(samples, sampleRate)
    }

    /** Convención: mono ShortArray a `sampleRate`. */
    fun analyzeSamples(samples: ShortArray, sampleRate: Int): Result {
        if (sampleRate <= 0 || samples.isEmpty()) {
            return Result(-1, -60f, 0f, 0L, max(0, sampleRate))
        }
        val n = samples.size
        val invMax = 1.0 / 32768.0
        // 1. Mono float en [-1, 1] + RMS global.
        var sumSq = 0.0
        var i = 0
        while (i < n) {
            val s = samples[i].toDouble() * invMax
            sumSq += s * s
            i++
        }
        val rms = sqrt(sumSq / n)
        val rmsDb = (20.0 * log10(max(rms, 1e-6))).toFloat().coerceIn(-60f, 0f)
        // 3. Energía normalizada: -36 dB -> 0, -6 dB -> 1.
        val energy = ((rmsDb + 36f) / 30f).coerceIn(0f, 1f)
        val durationMs = n.toLong() * 1000L / sampleRate

        // 4. BPM por envolvente de energía (si hay señal suficiente).
        val bpm = if (rms < MIN_RMS_FOR_BPM) {
            -1
        } else {
            estimateBpm(samples, n, sampleRate, invMax)
        }

        return Result(bpm, rmsDb, energy, durationMs, sampleRate)
    }

    private fun estimateBpm(samples: ShortArray, n: Int, sampleRate: Int, invMax: Double): Int {
        val hop = HOP_SIZE
        val frame = FRAME_SIZE
        val nFrames = if (n >= frame) (n - frame) / hop + 1 else 1
        // Energía RMS por frame.
        val env = FloatArray(nFrames)
        var k = 0
        while (k < nFrames) {
            val start = k * hop
            var sumSq = 0.0
            var j = 0
            val limit = min(frame, n - start)
            while (j < limit) {
                val s = samples[start + j].toDouble() * invMax
                sumSq += s * s
                j++
            }
            env[k] = sqrt(sumSq / frame).toFloat()
            k++
        }
        // Onset: subidas de la envolvente.
        val onset = FloatArray(nFrames)
        onset[0] = env[0]
        k = 1
        while (k < nFrames) {
            val d = env[k] - env[k - 1]
            onset[k] = if (d > 0f) d else 0f
            k++
        }
        // Lags que corresponden a 60..200 BPM.
        val lagMin = max(1, round(60.0 * sampleRate / hop / 200.0).toInt())
        val lagMax = round(60.0 * sampleRate / hop / 60.0).toInt()
        val maxLag = min(lagMax, nFrames - 1)
        if (maxLag < lagMin) {
            return -1
        }
        var bestLag = lagMin
        var bestScore = 0.0
        var lag = lagMin
        while (lag <= maxLag) {
            val limit = nFrames - lag
            var sum = 0.0
            var idx = 0
            while (idx < limit) {
                sum += onset[idx].toDouble() * onset[idx + lag].toDouble()
                idx++
            }
            val score = sum / limit // normalizada por (N - lag)
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
            lag++
        }
        if (bestScore <= 0.0) {
            return -1
        }
        var bpm = round(60.0 * sampleRate / (hop * bestLag)).toInt()
        // Heurística doble / medio tempo.
        if (bpm < 70 && bpm * 2 <= 200) {
            bpm *= 2
        } else if (bpm > 180 && bpm / 2 >= 60) {
            bpm /= 2
        }
        return bpm.coerceIn(1, 999)
    }
}
