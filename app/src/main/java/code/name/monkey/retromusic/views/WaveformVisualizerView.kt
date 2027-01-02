package code.name.monkey.retromusic.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import code.name.monkey.retromusic.extensions.DjPalette
import kotlin.math.max

class WaveformVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    enum class Mode { WAVEFORM, FFT }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private var frames = FloatArray(0)
    private var mode = Mode.WAVEFORM

    var intensity: Float = 0.8f
        set(value) {
            field = value.coerceIn(0.1f, 1f)
            invalidate()
        }

    var accentColor: Int = DjPalette.accent(context)
        set(value) {
            field = value
            linePaint.color = value
            barPaint.color = value
            invalidate()
        }

    init {
        linePaint.color = accentColor
        barPaint.color = accentColor
    }

    fun setMode(value: Mode) {
        if (mode == value) return
        mode = value
        invalidate()
    }

    fun showWaveform(values: FloatArray) {
        mode = Mode.WAVEFORM
        frames = values.copyOf()
        invalidate()
    }

    fun showFft(values: FloatArray) {
        mode = Mode.FFT
        frames = values.copyOf()
        invalidate()
    }

    fun clearFrames() {
        frames = FloatArray(0)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = width.toFloat()
        val height = height.toFloat()
        if (width <= 0f || height <= 0f) return
        if (frames.isEmpty()) {
            linePaint.strokeWidth = 2f
            canvas.drawLine(0f, height / 2f, width, height / 2f, linePaint)
            return
        }
        if (mode == Mode.WAVEFORM) drawWaveform(canvas, width, height) else drawFft(canvas, width, height)
    }

    private fun drawWaveform(canvas: Canvas, width: Float, height: Float) {
        path.reset()
        val center = height / 2f
        val amplitude = max(1f, height * 0.42f * intensity)
        frames.forEachIndexed { index, value ->
            val x = if (frames.size == 1) width / 2f else index.toFloat() * width / (frames.size - 1)
            val y = center - value.coerceIn(-1f, 1f) * amplitude
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        linePaint.strokeWidth = max(2f, height / 100f)
        canvas.drawPath(path, linePaint)
    }

    private fun drawFft(canvas: Canvas, width: Float, height: Float) {
        val count = minOf(frames.size, 64)
        if (count == 0) return
        val gap = max(1f, width * 0.008f)
        val barWidth = max(1f, (width - gap * (count - 1)) / count)
        for (index in 0 until count) {
            val sourceIndex = if (count == 1) 0 else index * (frames.size - 1) / (count - 1)
            val value = frames[sourceIndex].coerceIn(0f, 1f)
            val barHeight = max(2f, value * height * intensity)
            val left = index * (barWidth + gap)
            canvas.drawRect(left, height - barHeight, left + barWidth, height, barPaint)
        }
    }
}
