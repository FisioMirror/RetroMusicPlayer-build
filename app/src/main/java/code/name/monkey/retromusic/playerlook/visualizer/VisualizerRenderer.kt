/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.visualizer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import code.name.monkey.retromusic.playerlook.VisualizerLookStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Dibujo del visualizador, compartido por la vista, el overlay de portada y los temas.
 * Colores planos (sin degradados): un tono principal y opacidades del mismo tono.
 * El estado (valores suavizados y picos) vive acá para que la animación sea continua
 * a 60 fps aunque el [android.media.audiofx.Visualizer] entregue ~20 cuadros por segundo.
 */
class VisualizerRenderer(private val density: Float) {

    var style: VisualizerLookStyle = VisualizerLookStyle.BARS
    var color: Int = Color.WHITE
    /** 0.1..1. */
    var intensity: Float = 0.75f
    /** Opacidad global 0..1 (el modo «portada completa» usa menos). */
    var opacity: Float = 1f

    private var targetBands = FloatArray(0)
    private var bands = FloatArray(0)
    private var peaks = FloatArray(0)
    private var targetWave = FloatArray(0)
    private var wave = FloatArray(0)
    var level: Float = 0f
        private set
    var bass: Float = 0f
        private set
    private var lastFrameAt = 0L

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val rect = RectF()
    private val path = Path()

    fun submit(frame: VisualizerFrame) {
        lastFrameAt = System.currentTimeMillis()
        if (frame.bands.isNotEmpty()) {
            if (targetBands.size != frame.bands.size) {
                targetBands = FloatArray(frame.bands.size)
                bands = FloatArray(frame.bands.size)
                peaks = FloatArray(frame.bands.size)
            }
            System.arraycopy(frame.bands, 0, targetBands, 0, frame.bands.size)
        }
        if (frame.wave.isNotEmpty()) {
            val sampled = downsampleWave(frame.wave, WAVE_POINTS)
            if (targetWave.size != sampled.size) {
                targetWave = FloatArray(sampled.size)
                wave = FloatArray(sampled.size)
            }
            System.arraycopy(sampled, 0, targetWave, 0, sampled.size)
        }
        levelTarget = frame.rms
        bassTarget = frame.bass
    }

    private var levelTarget = 0f
    private var bassTarget = 0f

    /** Avanza un paso de animación. Devuelve `true` si todavía hay movimiento. */
    fun step(): Boolean {
        val stale = System.currentTimeMillis() - lastFrameAt > 180L
        if (stale) {
            for (i in targetBands.indices) targetBands[i] *= 0.82f
            for (i in targetWave.indices) targetWave[i] *= 0.80f
            levelTarget *= 0.8f
            bassTarget *= 0.8f
        }
        var moving = false
        for (i in bands.indices) {
            val next = VisualizerSignal.follow(bands[i], targetBands[i])
            if (kotlin.math.abs(next - bands[i]) > 0.002f) moving = true
            bands[i] = next
            val decayed = (peaks[i] - 0.010f).coerceAtLeast(0f)
            peaks[i] = max(bands[i], decayed)
            if (peaks[i] > 0.01f) moving = true
        }
        for (i in wave.indices) {
            val next = wave[i] + (targetWave[i] - wave[i]) * 0.45f
            if (kotlin.math.abs(next - wave[i]) > 0.002f) moving = true
            wave[i] = next
        }
        level = VisualizerSignal.follow(level, levelTarget, 0.5f, 0.12f)
        bass = VisualizerSignal.follow(bass, bassTarget, 0.6f, 0.10f)
        if (level > 0.004f || bass > 0.004f) moving = true
        return moving
    }

    /** Salta directo al objetivo (movimiento reducido). */
    fun snap() {
        for (i in bands.indices) {
            bands[i] = targetBands[i]
            peaks[i] = bands[i]
        }
        for (i in wave.indices) wave[i] = targetWave[i]
        level = levelTarget
        bass = bassTarget
    }

    val isSilent: Boolean
        get() = bands.all { it < 0.01f } && wave.all { kotlin.math.abs(it) < 0.01f }

    fun draw(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
        if (right - left <= 0f || bottom - top <= 0f) return
        when (style) {
            VisualizerLookStyle.BARS -> drawBars(canvas, left, top, right, bottom, mirror = false)
            VisualizerLookStyle.MIRROR -> drawBars(canvas, left, top, right, bottom, mirror = true)
            VisualizerLookStyle.WAVE -> drawWave(canvas, left, top, right, bottom, filled = true)
            VisualizerLookStyle.LINE -> drawWave(canvas, left, top, right, bottom, filled = false)
            VisualizerLookStyle.DOTS -> drawDots(canvas, left, top, right, bottom)
        }
    }

    private fun alpha(a: Float): Int = (255f * (a * opacity).coerceIn(0f, 1f)).toInt()

    private fun drawBars(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, mirror: Boolean) {
        val n = bands.size
        if (n == 0) return drawIdleLine(canvas, l, t, r, b)
        val w = r - l
        val h = b - t
        val gap = max(density * 2f, w * 0.010f)
        val barW = max(density, (w - gap * (n - 1)) / n)
        val radius = min(barW / 2f, density * 3f)
        val maxH = if (mirror) h * 0.48f else h * 0.94f
        val minH = density * 2f
        val center = t + h / 2f
        fill.color = color
        for (i in 0 until n) {
            val v = (bands[i] * (0.55f + intensity * 0.6f)).coerceIn(0f, 1f)
            val bh = max(minH, v * maxH)
            val x = l + i * (barW + gap)
            fill.alpha = alpha(0.55f + 0.45f * v)
            if (mirror) rect.set(x, center - bh, x + barW, center + bh)
            else rect.set(x, b - bh, x + barW, b)
            canvas.drawRoundRect(rect, radius, radius, fill)
            // Punta de pico que cae despacio (como un analizador de hardware).
            val p = (peaks[i] * (0.55f + intensity * 0.6f)).coerceIn(0f, 1f)
            val ph = p * maxH
            if (ph - bh > density * 3f) {
                val cap = max(density * 2f, barW * 0.28f)
                fill.alpha = alpha(0.5f)
                if (mirror) {
                    rect.set(x, center - ph - cap, x + barW, center - ph)
                    canvas.drawRoundRect(rect, radius, radius, fill)
                    rect.set(x, center + ph, x + barW, center + ph + cap)
                    canvas.drawRoundRect(rect, radius, radius, fill)
                } else {
                    rect.set(x, b - ph - cap, x + barW, b - ph)
                    canvas.drawRoundRect(rect, radius, radius, fill)
                }
            }
        }
    }

    private fun drawWave(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, filled: Boolean) {
        val n = wave.size
        if (n < 2) return drawIdleLine(canvas, l, t, r, b)
        val h = b - t
        val center = t + h / 2f
        val amp = h * 0.46f * (0.45f + intensity * 0.7f)
        val stepX = (r - l) / (n - 1)
        path.reset()
        var px = l
        var py = center - wave[0].coerceIn(-1f, 1f) * amp
        path.moveTo(px, py)
        for (i in 1 until n) {
            val x = l + i * stepX
            val y = center - wave[i].coerceIn(-1f, 1f) * amp
            path.quadTo(px, py, (px + x) / 2f, (py + y) / 2f)
            px = x
            py = y
        }
        path.lineTo(px, py)
        if (filled) {
            // Relleno plano translúcido bajo la curva (una sola opacidad, sin degradado).
            val area = Path(path)
            area.lineTo(r, center)
            area.lineTo(l, center)
            area.close()
            fill.color = color
            fill.alpha = alpha(0.18f)
            canvas.drawPath(area, fill)
        }
        stroke.color = color
        stroke.alpha = alpha(1f)
        stroke.strokeWidth = density * (if (filled) 2.2f else 1.6f)
        canvas.drawPath(path, stroke)
        if (!filled) {
            stroke.alpha = alpha(0.22f)
            stroke.strokeWidth = density
            canvas.drawLine(l, center, r, center, stroke)
        }
    }

    private fun drawDots(canvas: Canvas, l: Float, t: Float, r: Float, b: Float) {
        val n = bands.size
        if (n == 0) return drawIdleLine(canvas, l, t, r, b)
        val w = r - l
        val h = b - t
        val col = w / n
        val dot = min(col * 0.62f, density * 7f)
        val rows = max(4, (h / (dot * 1.45f)).toInt())
        val rowH = h / rows
        fill.color = color
        for (i in 0 until n) {
            val v = (bands[i] * (0.55f + intensity * 0.6f)).coerceIn(0f, 1f)
            val lit = (v * rows).toInt()
            val cx = l + col * i + col / 2f
            for (row in 0 until rows) {
                val cy = b - rowH * row - rowH / 2f
                fill.alpha = if (row < lit) alpha(0.35f + 0.65f * (row + 1f) / rows) else alpha(0.08f)
                canvas.drawCircle(cx, cy, dot / 2f, fill)
            }
        }
    }

    private fun drawIdleLine(canvas: Canvas, l: Float, t: Float, r: Float, b: Float) {
        stroke.color = color
        stroke.alpha = alpha(0.25f)
        stroke.strokeWidth = density * 1.5f
        val y = if (style == VisualizerLookStyle.BARS || style == VisualizerLookStyle.DOTS) b - density else (t + b) / 2f
        canvas.drawLine(l, y, r, y, stroke)
    }

    /**
     * Anillo radial alrededor de un círculo (disco de vinilo o portada circular): barras que
     * salen hacia afuera, espejadas a ambos lados para que el anillo quede simétrico.
     */
    fun drawRadial(canvas: Canvas, cx: Float, cy: Float, innerRadius: Float, maxLength: Float) {
        val n = bands.size
        stroke.color = color
        stroke.strokeCap = Paint.Cap.ROUND
        if (n == 0) {
            stroke.alpha = alpha(0.18f)
            stroke.strokeWidth = density * 1.2f
            canvas.drawCircle(cx, cy, innerRadius + density * 2f, stroke)
            return
        }
        val total = n * 2
        val stepAngle = (2.0 * PI / total)
        val barStroke = max(density * 1.6f, (2f * PI.toFloat() * innerRadius / total) * 0.45f)
        stroke.strokeWidth = barStroke
        for (j in 0 until total) {
            val i = if (j < n) j else total - 1 - j
            val v = (bands[i] * (0.55f + intensity * 0.6f)).coerceIn(0f, 1f)
            val len = density * 2f + v * maxLength
            val a = -PI / 2 + j * stepAngle
            val ca = cos(a).toFloat()
            val sa = sin(a).toFloat()
            stroke.alpha = alpha(0.35f + 0.65f * v)
            canvas.drawLine(
                cx + ca * innerRadius, cy + sa * innerRadius,
                cx + ca * (innerRadius + len), cy + sa * (innerRadius + len),
                stroke
            )
        }
    }

    private fun downsampleWave(source: FloatArray, count: Int): FloatArray {
        if (source.size <= count) return source.copyOf()
        val out = FloatArray(count)
        for (i in 0 until count) {
            val from = i * source.size / count
            val to = max(from + 1, (i + 1) * source.size / count).coerceAtMost(source.size)
            var peak = 0f
            for (j in from until to) if (kotlin.math.abs(source[j]) > kotlin.math.abs(peak)) peak = source[j]
            out[i] = peak
        }
        return out
    }

    private companion object {
        const val WAVE_POINTS = 96
    }
}
