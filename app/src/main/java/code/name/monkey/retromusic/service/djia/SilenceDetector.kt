package code.name.monkey.retromusic.service.djia

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * DJ-A4 — Detección pura de silencios y marcadores de intro/outro sobre PCM 16-bit.
 *
 * Sin imports de Android ni de Room: se puede probar en JVM igual que [AudioDspAnalyzer].
 * **Regla 9**: los marcadores son solo metadata; este objeto NUNCA recorta ni modifica audio.
 *
 * Convenciones:
 *  - Se trabaja por frames de 20 ms; cada frame se clasifica como silencio si su RMS en dBFS
 *    queda por debajo de un umbral efectivo [Markers.effectiveThresholdDb].
 *  - [Config.thresholdDb] es el umbral base (default -40 dBFS; más alto = más permisivo).
 *  - Umbral adaptativo: si `adaptiveMarginDb > 0`, el umbral efectivo es
 *    `min(thresholdDb, loudnessGlobal - margen)`, de modo que una pista muy silenciosa
 *    (nivel global por debajo del umbral) no se marque entera como silencio.
 *  - `introMs` = fin del silencio inicial (0 si la pista empieza con sonido o el silencio
 *    inicial dura menos que [Config.minSilenceMs]).
 *  - `outroMs` = inicio del silencio final (duración total si la pista termina con sonido).
 *  - `internalSilences` = silencios entre sonido y sonido que superan [Config.minSilenceMs].
 *  - `confidence` = 1 - proporción de frames "borderline" (a ±[BORDERLINE_DB] dB del umbral).
 *  - Pista entera en silencio: `allSilent = true`, `introMs = 0`, `outroMs = durationMs`,
 *    `internalSilences` vacío (no hay ventana de música útil que marcar).
 *  - Entrada inválida (sampleRate <= 0, PCM vacío, canales <= 0): valores centinela con
 *    `confidence = 0f` y `allSilent = false`.
 */
object SilenceDetector {

    const val DEFAULT_THRESHOLD_DB: Float = -40f
    const val DEFAULT_MIN_SILENCE_MS: Int = 500
    const val DEFAULT_ADAPTIVE_MARGIN_DB: Float = 6f
    const val BORDERLINE_DB: Float = 3f

    private const val FRAME_MS: Int = 20
    private const val DB_FLOOR: Float = -120f
    private const val GLOBAL_FLOOR_DB: Float = -90f
    private const val MIN_RMS: Double = 1e-6

    /** Umbrales configurables (globales o por pista). */
    data class Config(
        val thresholdDb: Float = DEFAULT_THRESHOLD_DB,
        val minSilenceMs: Int = DEFAULT_MIN_SILENCE_MS,
        val adaptiveMarginDb: Float = DEFAULT_ADAPTIVE_MARGIN_DB
    )

    /** Rango de silencio en milisegundos (inclusive inicio, exclusivo fin). */
    data class SilenceRange(val startMs: Long, val endMs: Long) {
        val durationMs: Long get() = endMs - startMs
    }

    /** Resultado del análisis: marcadores de intro/outro + silencios internos + confianza. */
    data class Markers(
        val durationMs: Long,
        val introMs: Long,
        val outroMs: Long,
        val internalSilences: List<SilenceRange>,
        val confidence: Float,
        val effectiveThresholdDb: Float,
        val allSilent: Boolean
    )

    /** Analiza muestras mono PCM16. */
    fun detect(samples: ShortArray, sampleRate: Int, config: Config = Config()): Markers {
        if (sampleRate <= 0 || samples.isEmpty()) return invalid(config)

        val n = samples.size
        val durationMs = n.toLong() * 1000L / sampleRate
        val frameLen = max(1, sampleRate * FRAME_MS / 1000)
        val frameCount = (n + frameLen - 1) / frameLen
        if (frameCount <= 0) return invalid(config)

        val invMax = 1.0 / 32768.0
        // 1. Loudness global (RMS) en dBFS, acotada para evitar -infinito.
        var sumSq = 0.0
        var i = 0
        while (i < n) {
            val s = samples[i].toDouble() * invMax
            sumSq += s * s
            i++
        }
        val globalDb = (20.0 * log10(max(sqrt(sumSq / n), MIN_RMS))).toFloat()
            .coerceIn(GLOBAL_FLOOR_DB, 0f)

        // 2. Umbral efectivo (adaptativo si el margen es positivo).
        val margin = config.adaptiveMarginDb.coerceAtLeast(0f)
        val threshold = if (margin > 0f) {
            min(config.thresholdDb, globalDb - margin)
        } else {
            config.thresholdDb
        }

        // 3. RMS por frame de 20 ms.
        val frameDb = FloatArray(frameCount)
        var f = 0
        while (f < frameCount) {
            val start = f * frameLen
            val end = min(n, start + frameLen)
            var acc = 0.0
            var j = start
            while (j < end) {
                val s = samples[j].toDouble() * invMax
                acc += s * s
                j++
            }
            val len = (end - start).coerceAtLeast(1)
            val rms = sqrt(acc / len)
            frameDb[f] = (20.0 * log10(max(rms, MIN_RMS))).toFloat().coerceIn(DB_FLOOR, 0f)
            f++
        }

        // 4. Clasificación por frame + confianza (frames cerca del umbral).
        val silent = BooleanArray(frameCount)
        var borderline = 0
        var silentFrames = 0
        f = 0
        while (f < frameCount) {
            val isSilent = frameDb[f] < threshold
            silent[f] = isSilent
            if (isSilent) silentFrames++
            if (abs(frameDb[f] - threshold) <= BORDERLINE_DB) borderline++
            f++
        }
        val confidence = (1f - borderline.toFloat() / frameCount.toFloat()).coerceIn(0f, 1f)
        val allSilent = silentFrames == frameCount

        // 5. Pista entera en silencio: no hay ventana de música útil.
        if (allSilent) {
            return Markers(
                durationMs = durationMs,
                introMs = 0L,
                outroMs = durationMs,
                internalSilences = emptyList(),
                confidence = confidence,
                effectiveThresholdDb = threshold,
                allSilent = true
            )
        }

        // 6. Agrupar frames silenciosos contiguos en rangos (>= minSilenceMs).
        val minMs = config.minSilenceMs.coerceAtLeast(0).toLong()
        val runs = ArrayList<SilenceRange>()
        var runStart = -1
        f = 0
        while (f <= frameCount) {
            val isSilent = f < frameCount && silent[f]
            if (isSilent && runStart < 0) {
                runStart = f
            } else if (!isSilent && runStart >= 0) {
                val startMs = runStart.toLong() * frameLen * 1000L / sampleRate
                val endMs = min(durationMs, f.toLong() * frameLen * 1000L / sampleRate)
                val range = SilenceRange(startMs, endMs)
                if (range.durationMs >= minMs) runs.add(range)
                runStart = -1
            }
            f++
        }

        // 7. Intro/outro (primer/último rango que toca los extremos) y silencios internos.
        val leadingIdx = runs.indexOfFirst { it.startMs == 0L }
        val trailingIdx = runs.indexOfLast { it.endMs == durationMs }
        val introMs = if (leadingIdx >= 0) runs[leadingIdx].endMs else 0L
        val outroMs = if (trailingIdx >= 0) runs[trailingIdx].startMs else durationMs
        val internal = runs.filterIndexed { idx, _ -> idx != leadingIdx && idx != trailingIdx }

        return Markers(
            durationMs = durationMs,
            introMs = introMs,
            outroMs = outroMs,
            internalSilences = internal,
            confidence = confidence,
            effectiveThresholdDb = threshold,
            allSilent = false
        )
    }

    /**
     * Analiza PCM 16-bit little-endian con `channels` canales entrelazados.
     * Promedia los canales a mono igual que [AudioDspAnalyzer.analyzePcm16].
     */
    fun detectPcm16(
        pcm: ByteArray,
        sampleRate: Int,
        channels: Int = 1,
        config: Config = Config()
    ): Markers {
        if (sampleRate <= 0 || pcm.isEmpty() || channels <= 0) return invalid(config)
        val totalSamples = pcm.size / 2
        val sampleCount = totalSamples / channels
        if (sampleCount <= 0) return invalid(config)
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
            samples[c] = (sum / channels).toShort()
            c++
        }
        return detect(samples, sampleRate, config)
    }

    /**
     * Serializa silencios internos al formato compacto `inicioMs-finMs;inicioMs-finMs`
     * que persiste `DjIntroOutroMarkerEntity.internalSilences`.
     */
    fun encodeRanges(ranges: List<SilenceRange>): String =
        ranges.joinToString(";") { "${it.startMs}-${it.endMs}" }

    /**
     * Decodifica el formato de [encodeRanges]. Tolerante a datos corruptos: ignora
     * segmentos inválidos (no numéricos, inicio negativo o fin <= inicio) y nunca lanza.
     */
    fun decodeRanges(text: String): List<SilenceRange> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<SilenceRange>()
        for (part in text.split(';')) {
            val p = part.trim()
            if (p.isEmpty()) continue
            val dash = p.indexOf('-')
            if (dash <= 0 || dash >= p.length - 1) continue
            val start = p.substring(0, dash).trim().toLongOrNull() ?: continue
            val end = p.substring(dash + 1).trim().toLongOrNull() ?: continue
            if (start < 0L || end <= start) continue
            out.add(SilenceRange(start, end))
        }
        return out
    }

    private fun invalid(config: Config): Markers = Markers(
        durationMs = 0L,
        introMs = 0L,
        outroMs = 0L,
        internalSilences = emptyList(),
        confidence = 0f,
        effectiveThresholdDb = config.thresholdDb,
        allSilent = false
    )
}
