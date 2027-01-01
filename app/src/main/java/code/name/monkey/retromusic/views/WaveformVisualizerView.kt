package code.name.monkey.retromusic.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Visualizador de la señal de audio (onda o espectro FFT) con estética sobria tipo Apple Music /
 * TIDAL: colores planos del acento de Retro Music (sin degradados), barras FFT espejadas con
 * puntas que decaen, onda suavizada con reflejo tenue y riel de guía hairline.
 *
 * La transición entre cuadros se interpola en el hilo de UI sólo mientras hay señal; al dejar
 * de recibir datos, la onda se aquieta sola y el bucle se detiene (sin invalidaciones ociosas).
 * Con movimiento reducido se dibuja directo, sin interpolación.
 */
class WaveformVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    enum class Mode { WAVEFORM, FFT }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    private val path = Path()
    private val mirrorPath = Path()
    private val rect = RectF()

    private var mode = Mode.WAVEFORM
    private var rawFrames = FloatArray(0)
    private var target = FloatArray(0)
    private var current = FloatArray(0)
    private var peaks = FloatArray(FFT_BARS)
    private var animating = false
    private var attached = true
    private var lastFrameAt = 0L
    private var idle = true

    var intensity: Float = 0.8f
        set(value) {
            field = value.coerceIn(0.1f, 1f)
            invalidate()
        }

    var accentColor: Int = DjPalette.accent(context)
        set(value) {
            field = value
            invalidate()
        }

    private val tick = Runnable { step() }

    init {
        linePaint.color = accentColor
        barPaint.color = accentColor
        capPaint.color = accentColor
    }

    fun setMode(value: Mode) {
        if (mode == value) return
        mode = value
        resetFrames()
        invalidate()
    }

    fun showWaveform(values: FloatArray) {
        mode = Mode.WAVEFORM
        acceptFrames(values)
    }

    fun showFft(values: FloatArray) {
        mode = Mode.FFT
        acceptFrames(values)
    }

    fun clearFrames() {
        removeCallbacks(tick)
        animating = false
        rawFrames = FloatArray(0)
        target = FloatArray(0)
        current = FloatArray(0)
        peaks = FloatArray(FFT_BARS)
        idle = true
        invalidate()
    }

    private fun resetFrames() {
        removeCallbacks(tick)
        animating = false
        rawFrames = FloatArray(0)
        target = FloatArray(0)
        current = FloatArray(0)
        peaks = FloatArray(FFT_BARS)
        idle = true
    }

    private fun acceptFrames(values: FloatArray) {
        if (values.isEmpty()) {
            clearFrames()
            return
        }
        rawFrames = values.copyOf()
        lastFrameAt = System.currentTimeMillis()
        idle = false
        val next = downsample(rawFrames, if (mode == Mode.FFT) FFT_BARS else WAVE_POINTS)
        if (!context.motionEnabled()) {
            target = next
            current = next.copyOf()
            updatePeaksInstant()
            invalidate()
            return
        }
        if (target.size != next.size) {
            target = next
            current = next.copyOf()
        } else {
            target = next
        }
        schedule()
    }

    private fun updatePeaksInstant() {
        if (mode != Mode.FFT) return
        for (i in 0 until min(FFT_BARS, current.size)) peaks[i] = current[i]
    }

    private fun schedule() {
        if (!attached || animating) return
        animating = true
        postOnAnimation(tick)
    }

    private fun step() {
        if (!attached) {
            animating = false
            return
        }
        if (!context.motionEnabled()) {
            current = target.copyOf()
            updatePeaksInstant()
            invalidate()
            animating = false
            return
        }
        val size = target.size
        if (current.size != size) current = FloatArray(size)
        var moving = false
        val ease = 0.38f
        for (i in 0 until size) {
            val delta = target[i] - current[i]
            if (abs(delta) > 0.004f) {
                current[i] += delta * ease
                moving = true
            }
        }
        if (mode == Mode.FFT) {
            if (peaks.size != FFT_BARS) peaks = FloatArray(FFT_BARS)
            for (i in 0 until FFT_BARS) {
                val v = current.getOrElse(i) { 0f }
                val decayed = (peaks[i] - PEAK_DECAY).coerceAtLeast(0f)
                peaks[i] = max(v, decayed)
                if (peaks[i] > 0.012f) moving = true
            }
        } else if (peaks.any { it != 0f }) {
            peaks = FloatArray(FFT_BARS)
        }
        // Sin cuadros nuevos, la señal se aquieta con un decaimiento suave.
        val stale = System.currentTimeMillis() - lastFrameAt > 140L
        if (stale) {
            var energy = 0f
            for (i in target.indices) {
                target[i] *= 0.86f
                energy += target[i]
            }
            if (energy > 0.004f) moving = true else idle = true
        }
        invalidate()
        if (moving) {
            postOnAnimation(tick)
        } else {
            animating = false
        }
    }

    private fun downsample(source: FloatArray, count: Int): FloatArray {
        val out = FloatArray(count)
        if (source.isEmpty()) return out
        if (mode == Mode.FFT) {
            for (i in 0 until count) {
                val from = i * source.size / count
                val to = max(from + 1, (i + 1) * source.size / count).coerceAtMost(source.size)
                var sum = 0f
                for (j in from until to) sum += source[j].coerceIn(0f, 1f)
                out[i] = (sum / (to - from)).coerceIn(0f, 1f)
            }
        } else {
            // Onda: conserva el pico con signo de cada tramo para no perder transientes.
            for (i in 0 until count) {
                val from = i * source.size / count
                val to = max(from + 1, (i + 1) * source.size / count).coerceAtMost(source.size)
                var peak = 0f
                for (j in from until to) {
                    val value = source[j].coerceIn(-1f, 1f)
                    if (abs(value) > abs(peak)) peak = value
                }
                out[i] = peak
            }
        }
        return out
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        if (!idle && context.motionEnabled()) schedule()
    }

    override fun onDetachedFromWindow() {
        attached = false
        animating = false
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = width.toFloat()
        val height = height.toFloat()
        if (width <= 0f || height <= 0f) return
        val palette = context.uiPalette()
        drawGuides(canvas, width, height, palette.textSecondary)
        if (current.isEmpty() || idle) {
            drawIdle(canvas, width, height)
            return
        }
        if (mode == Mode.FFT) drawFft(canvas, width, height, palette.textSecondary)
        else drawWaveform(canvas, width, height)
    }

    private fun drawGuides(canvas: Canvas, width: Float, height: Float, tone: Int) {
        guidePaint.color = tone.withAlphaF(0.10f)
        val center = height / 2f
        for (fraction in floatArrayOf(0.25f, 0.5f, 0.75f)) {
            val y = height * fraction
            guidePaint.alpha = if (fraction == 0.5f) 46 else 22
            canvas.drawLine(0f, y, width, y, guidePaint)
        }
        // Marcas verticales tenues cada cuarto, como una retícula de osciloscopio.
        guidePaint.alpha = 16
        for (i in 1 until 4) {
            val x = width * i / 4f
            canvas.drawLine(x, center - height * 0.36f, x, center + height * 0.36f, guidePaint)
        }
    }

    private fun drawIdle(canvas: Canvas, width: Float, height: Float) {
        val center = height / 2f
        linePaint.color = accentColor.withAlphaF(0.38f)
        linePaint.strokeWidth = context.dpToPx(2).coerceAtLeast(2).toFloat()
        val ticks = 19
        val tickWidth = width * 0.55f
        val startX = (width - tickWidth) / 2f
        val gap = tickWidth / (ticks - 1)
        for (i in 0 until ticks) {
            val distance = abs(i - (ticks - 1) / 2f) / ((ticks - 1) / 2f)
            val half = (height * 0.03f + height * 0.07f * (1f - distance)) * intensity
            val x = startX + i * gap
            canvas.drawLine(x, center - half, x, center + half, linePaint)
        }
    }

    private fun drawWaveform(canvas: Canvas, width: Float, height: Float) {
        val count = current.size
        if (count < 2) return
        val center = height / 2f
        val amplitude = max(1f, height * 0.40f * intensity)
        val stepX = width / (count - 1)
        fun build(target: Path, mirror: Boolean) {
            target.reset()
            var prevX = 0f
            var prevY = center - current[0].coerceIn(-1f, 1f) * amplitude * (if (mirror) -1f else 1f)
            target.moveTo(prevX, prevY)
            for (i in 1 until count) {
                val x = i * stepX
                val y = center - current[i].coerceIn(-1f, 1f) * amplitude * (if (mirror) -1f else 1f)
                val midX = (prevX + x) / 2f
                val midY = (prevY + y) / 2f
                target.quadTo(prevX, prevY, midX, midY)
                prevX = x
                prevY = y
            }
            target.lineTo(prevX, prevY)
        }
        linePaint.strokeWidth = context.dpToPx(2).coerceAtLeast(2).toFloat()
        build(mirrorPath, mirror = true)
        linePaint.color = accentColor.withAlphaF(0.22f)
        canvas.drawPath(mirrorPath, linePaint)
        build(path, mirror = false)
        linePaint.color = accentColor
        canvas.drawPath(path, linePaint)
    }

    private fun drawFft(canvas: Canvas, width: Float, height: Float, tone: Int) {
        val count = FFT_BARS
        if (current.isEmpty()) return
        val padding = width * 0.02f
        val usable = width - padding * 2f
        val gap = max(2f * resources.displayMetrics.density, usable * 0.014f)
        val barWidth = max(1f, (usable - gap * (count - 1)) / count)
        val center = height / 2f
        val maxAmp = height * 0.42f * intensity
        val radius = min(barWidth / 2f, context.dpToPx(2).toFloat())
        barPaint.color = accentColor
        capPaint.color = tone.withAlphaF(0.55f)
        for (i in 0 until count) {
            val value = current.getOrElse(i) { 0f }.coerceIn(0f, 1f)
            val left = padding + i * (barWidth + gap)
            val half = max(context.dpToPx(1).toFloat(), value * maxAmp)
            val alpha = (120 + (value * 135f)).toInt().coerceIn(120, 255)
            barPaint.alpha = alpha
            rect.set(left, center - half, left + barWidth, center + half)
            canvas.drawRoundRect(rect, radius, radius, barPaint)
            // Punta de pico: se desprende apenas por encima de la barra y decae lento.
            val peakValue = peaks.getOrElse(i) { value }.coerceIn(0f, 1f)
            val peakHalf = peakValue * maxAmp
            if (peakHalf - half > context.dpToPx(1).toFloat()) {
                val capHeight = max(context.dpToPx(2).toFloat(), barWidth * 0.32f)
                val gapPx = context.dpToPx(2).toFloat()
                barPaint.alpha = 255
                capPaint.alpha = 150
                rect.set(left, center - peakHalf - capHeight - gapPx, left + barWidth, center - peakHalf - gapPx)
                canvas.drawRoundRect(rect, radius, radius, capPaint)
                rect.set(left, center + peakHalf + gapPx, left + barWidth, center + peakHalf + gapPx + capHeight)
                canvas.drawRoundRect(rect, radius, radius, capPaint)
            }
        }
    }

    private companion object {
        const val FFT_BARS = 44
        const val WAVE_POINTS = 120
        const val PEAK_DECAY = 0.012f
    }
}
