package code.name.monkey.retromusic.views

import code.name.monkey.retromusic.extensions.DjPalette

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.themeColorAttr
import com.google.android.material.R as MaterialR
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Anillo de afinidad con porcentaje centrado y barrido animado. */
class ScoreRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val arcRect = RectF()
    private var displayed = 0f
    private var animator: ValueAnimator? = null
    private var primary = Color.WHITE
    private var track = Color.DKGRAY
    private var onSurface = Color.WHITE
    private var colorsResolved = false

    /**
     * Si es false el anillo no dibuja el porcentaje (filas de lista: el número vive sólo en
     * el anillo grande del hero y en la descripción accesible, sin duplicarlo en texto).
     */
    var showLabel: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    fun setScore(score: Float, animate: Boolean = true) {
        val target = score.coerceIn(0f, 1f)
        animator?.cancel()
        if (!animate || !context.motionEnabled()) {
            displayed = target
            updateContentDescription()
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, target).apply {
            duration = 700L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener { animation ->
                displayed = animation.animatedValue as Float
                updateContentDescription()
                invalidate()
            }
            start()
        }
    }

    private fun updateContentDescription() {
        contentDescription = context.getString(
            R.string.dj_rec_affinity_percent,
            (displayed * 100).roundToInt()
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resolveColors()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    private fun resolveColors() {
        if (colorsResolved) return
        primary = DjPalette.accent(context)
        track = DjPalette.tint(context, 0.14f)
        onSurface = context.themeColorAttr(MaterialR.attr.colorOnSurface, MaterialR.attr.colorOnSurface)
        colorsResolved = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        resolveColors()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val size = min(w, h)
        val stroke = max(4f * resources.displayMetrics.density, size * 0.11f)
        val pad = stroke / 2f + 1f * resources.displayMetrics.density
        val cx = w / 2f
        val cy = h / 2f
        val radius = (size - pad * 2f) / 2f
        if (radius <= 0f) return
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        trackPaint.strokeWidth = stroke
        trackPaint.color = track
        arcPaint.strokeWidth = stroke
        arcPaint.color = primary
        canvas.drawCircle(cx, cy, radius, trackPaint)
        val sweep = 360f * displayed.coerceIn(0f, 1f)
        if (sweep > 0.5f) {
            canvas.drawArc(arcRect, -90f, sweep, false, arcPaint)
        }

        if (!showLabel) {
            // Punto central en el acento: indica afinidad sin repetir la cifra.
            textPaint.color = primary
            textPaint.alpha = (90 + 165 * displayed).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, stroke * 0.55f, textPaint)
            textPaint.alpha = 255
            return
        }
        val textSize = size * 0.30f
        textPaint.textSize = textSize
        textPaint.color = onSurface
        canvas.drawText("${(displayed * 100).roundToInt()}%", cx, cy + textSize * 0.34f, textPaint)
    }
}
