/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.visualizer

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/** Un cuadro ya procesado del visualizador. Valores normalizados. */
class VisualizerFrame(
    /** Bandas logarítmicas 0..1, de graves a agudos. */
    val bands: FloatArray,
    /** Forma de onda -1..1. */
    val wave: FloatArray,
    /** Nivel RMS 0..1 de la onda. */
    val rms: Float,
    /** Energía de graves 0..1 (primer sexto de las bandas). */
    val bass: Float
) {
    companion object {
        val EMPTY = VisualizerFrame(FloatArray(0), FloatArray(0), 0f, 0f)
    }
}

/**
 * Conversión pura (testeable en JVM) de los datos crudos de [android.media.audiofx.Visualizer].
 *
 * - La forma de onda llega como PCM **sin signo** de 8 bits (128 = silencio).
 * - La FFT llega como pares (real, imaginario) con signo: `fft[0]` es DC, `fft[1]` Nyquist y
 *   desde `fft[2]` vienen los pares de cada bin. Se agrupan en bandas con escala logarítmica
 *   (como los analizadores de estudio) y se pasan a dB, con una leve compensación de agudos.
 */
object VisualizerSignal {

    private const val EPS = 1e-6

    fun waveform(bytes: ByteArray?): FloatArray {
        if (bytes == null || bytes.isEmpty()) return FloatArray(0)
        return FloatArray(bytes.size) { i -> (((bytes[i].toInt() and 0xff) - 128) / 128f).coerceIn(-1f, 1f) }
    }

    /** Magnitudes por bin (0..~1). El índice 0 es DC. */
    fun magnitudes(fft: ByteArray?): FloatArray {
        if (fft == null || fft.size < 4) return FloatArray(0)
        val bins = fft.size / 2
        val out = FloatArray(bins)
        out[0] = abs(fft[0].toInt()) / 128f
        val norm = (128.0 * sqrt(2.0)).toFloat()
        for (k in 1 until bins) {
            val re = fft[2 * k].toFloat()
            val im = fft[2 * k + 1].toFloat()
            out[k] = (sqrt(re * re + im * im) / norm).coerceIn(0f, 1f)
        }
        return out
    }

    /**
     * Agrupa [mags] en [bandCount] bandas logarítmicas sin repetir bins en los graves.
     * Devuelve valores 0..1 mapeando [minDb]..[maxDb]. [tiltDb] suma hasta ese valor en la
     * banda más aguda para compensar la caída natural de energía.
     */
    fun logBands(
        mags: FloatArray,
        bandCount: Int,
        minDb: Float = -52f,
        maxDb: Float = -8f,
        tiltDb: Float = 9f
    ): FloatArray {
        val out = FloatArray(bandCount.coerceAtLeast(0))
        if (bandCount <= 0 || mags.size < 2) return out
        val size = mags.size
        val lo = 1.0
        val hi = size.toDouble()
        var prevTo = 1
        for (b in 0 until bandCount) {
            val start = lo * (hi / lo).pow(b.toDouble() / bandCount)
            val end = lo * (hi / lo).pow((b + 1).toDouble() / bandCount)
            var from = max(prevTo, floor(start).toInt()).coerceIn(1, size - 1)
            var to = max(from + 1, ceil(end).toInt()).coerceAtMost(size)
            if (from >= to) {
                from = size - 1
                to = size
            }
            var peak = 0f
            for (k in from until to) if (mags[k] > peak) peak = mags[k]
            prevTo = to
            val db = 20f * log10(peak.toDouble() + EPS).toFloat() + tiltDb * (b.toFloat() / bandCount)
            out[b] = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
        }
        return out
    }

    fun rms(wave: FloatArray): Float {
        if (wave.isEmpty()) return 0f
        var sum = 0.0
        for (v in wave) sum += v * v
        return sqrt(sum / wave.size).toFloat().coerceIn(0f, 1f)
    }

    fun bass(bands: FloatArray): Float {
        if (bands.isEmpty()) return 0f
        val n = max(1, bands.size / 6)
        var sum = 0f
        for (i in 0 until n) sum += bands[i]
        return (sum / n).coerceIn(0f, 1f)
    }

    /**
     * Seguimiento asimétrico (ataque rápido, caída lenta) como un vúmetro analógico.
     * Devuelve el nuevo valor.
     */
    fun follow(current: Float, target: Float, attack: Float = 0.55f, release: Float = 0.14f): Float {
        val k = if (target > current) attack else release
        return current + (target - current) * k.coerceIn(0f, 1f)
    }

    fun frame(waveBytes: ByteArray?, fftBytes: ByteArray?, bandCount: Int): VisualizerFrame {
        val wave = waveform(waveBytes)
        val bands = logBands(magnitudes(fftBytes), bandCount)
        return VisualizerFrame(bands, wave, rms(wave), bass(bands))
    }
}
