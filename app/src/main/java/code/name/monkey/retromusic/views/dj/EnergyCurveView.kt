package code.name.monkey.retromusic.views.dj

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.motionEnabled
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Curva de energía de la sesión DJ (Lovable-UI-DJ): un punto por canción, unido con una
 * curva suave, con separadores entre bloques (calentamiento, set principal, cierre).
 * Se "dibuja" de izquierda a derecha al cambiar la mezcla, como un trazo de osciloscopio.
 * Colores sólidos del acento de Retro Music; el área inferior es el acento translúcido.
 */
class EnergyCurveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var values: FloatArray = FloatArray(0)
    private var boundaries: IntArray = IntArray(0)
    private var highlight = -1
    private var reveal = 1f
    private var animator: ValueAnimator? = null

    private val linePath = Path()
    private val fillPath = Path()
    private val partial = Path()
    private val measure = PathMeasure()

    /**
     * @param energies energía 0..1 por canción, en orden de la mezcla.
     * @param blockStarts índices donde empieza cada bloque (sin el 0).
     */
    fun setCurve(energies: List<Float>, blockStarts: List<Int>, animate: Boolean = true) {
        values = energies.map { it.coerceIn(0f, 1f) }.toFloatArray()
        boundaries = blockStarts.filter { it in 1 until energies.size }.toIntArray()
        highlight = highlight.coerceAtMost(values.size - 1)
        contentDescription = if (values.isEmpty()) null else context.getString(
            R.string.dj_ui_curve_description,
            values.size,
            (values.average() * 100).roundToInt()
        )
        animator?.cancel()
        if (!animate || !context.motionEnabled() || values.size < 2) {
            reveal = 1f
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
            addUpdateListener {
                reveal = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Resalta la canción [index] (por ejemplo la que está sonando). -1 = ninguna. */
    fun setHighlight(index: Int) {
        highlight = index
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val density = resources.displayMetrics.density
        val accent = DjPalette.accent(context)
        val onSurface = DjPalette.onSurface(context)
        val padX = 6f * density
        val padTop = 8f * density
        val padBottom = 6f * density
        val usableH = h - padTop - padBottom

        // Rejilla horizontal muy tenue (25/50/75 %).
        gridPaint.strokeWidth = 1f * density
        gridPaint.color = onSurface
        gridPaint.alpha = 22
        for (q in 1..3) {
            val y = padTop + usableH * (1f - q / 4f)
            canvas.drawLine(padX, y, w - padX, y, gridPaint)
        }

        if (values.size < 2) {
            gridPaint.alpha = 60
            val y = padTop + usableH * 0.5f
            canvas.drawLine(padX, y, w - padX, y, gridPaint)
            return
        }

        val step = (w - padX * 2f) / (values.size - 1)
        fun x(i: Int) = padX + step * i
        fun y(i: Int) = padTop + usableH * (1f - values[i])

        // Separadores de bloque.
        gridPaint.alpha = 55
        for (b in boundaries) {
            val bx = (x(b - 1) + x(b)) / 2f
            canvas.drawLine(bx, padTop, bx, h - padBottom, gridPaint)
        }

        linePath.reset()
        linePath.moveTo(x(0), y(0))
        for (i in 1 until values.size) {
            val px = x(i - 1)
            val py = y(i - 1)
            val cx = x(i)
            val cy = y(i)
            val mid = (px + cx) / 2f
            linePath.cubicTo(mid, py, mid, cy, cx, cy)
        }

        measure.setPath(linePath, false)
        val length = measure.length
        partial.reset()
        measure.getSegment(0f, length * reveal, partial, true)
        val revealX = padX + (w - padX * 2f) * reveal

        fillPath.reset()
        fillPath.addPath(partial)
        fillPath.lineTo(revealX, h - padBottom)
        fillPath.lineTo(x(0), h - padBottom)
        fillPath.close()
        fillPaint.color = accent
        fillPaint.alpha = 38
        canvas.drawPath(fillPath, fillPaint)

        linePaint.strokeWidth = max(2f * density, h * 0.035f)
        linePaint.color = accent
        canvas.drawPath(partial, linePaint)

        val r = 2.6f * density
        for (i in values.indices) {
            val px = x(i)
            if (px > revealX + 0.5f) break
            if (i == highlight) {
                dotPaint.color = accent
                dotPaint.alpha = 70
                canvas.drawCircle(px, y(i), r * 3.2f, dotPaint)
                dotPaint.alpha = 255
                dotPaint.color = onSurface
                canvas.drawCircle(px, y(i), r * 1.5f, dotPaint)
            } else {
                dotPaint.color = accent
                dotPaint.alpha = 255
                canvas.drawCircle(px, y(i), r, dotPaint)
            }
        }
    }
}
