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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Medidor de energía del DJ en forma de arco (0–100%) con aguja luminosa y valor animado.
 * Acompaña los cambios de ánimo/energía de la sesión.
 */
class EnergyArcView @JvmOverloads constructor(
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
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcRect = RectF()
    private var energy = 0f
    private var displayed = 0f
    private var animator: ValueAnimator? = null
    private var primary = Color.WHITE
    private var accent = Color.WHITE
    private var track = Color.DKGRAY
    private var onSurface = Color.WHITE
    private var colorsResolved = false

    private val startAngle = 140f
    private val sweepAngle = 260f

    fun setEnergy(value: Float, animate: Boolean = true) {
        val target = value.coerceIn(0f, 1f)
        energy = target
        animator?.cancel()
        if (!animate || !context.motionEnabled()) {
            displayed = target
            updateContentDescription()
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(displayed, target).apply {
            duration = 650L
            interpolator = DecelerateInterpolator(1.6f)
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
            R.string.dj_session_energy_percent,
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
        // Lovable-UI-DJ: el arco sigue el acento de Retro Music (sin secundario M3, que en
        // la paleta base es morado) y la pista es una mezcla sólida acento/superficie.
        primary = DjPalette.accent(context)
        accent = primary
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
        val stroke = max(6f * resources.displayMetrics.density, size * 0.085f)
        val pad = stroke / 2f + 2f * resources.displayMetrics.density
        val cx = w / 2f
        val cy = h / 2f
        val radius = (size - pad * 2f) / 2f
        if (radius <= 0f) return
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        trackPaint.strokeWidth = stroke
        trackPaint.color = track
        arcPaint.strokeWidth = stroke
        arcPaint.color = primary

        canvas.drawArc(arcRect, startAngle, sweepAngle, false, trackPaint)

        // Marcas de escala por dentro del arco (como un dial de mesa de mezclas).
        val density = resources.displayMetrics.density
        tickPaint.strokeWidth = 1.4f * density
        tickPaint.color = onSurface
        val inner = radius - stroke * 0.9f
        val outer = inner - 3.5f * density
        for (i in 0..TICKS) {
            val angle = Math.toRadians((startAngle + sweepAngle * i / TICKS).toDouble())
            val lit = i.toFloat() / TICKS <= displayed + 0.001f
            tickPaint.alpha = if (lit) 150 else 45
            canvas.drawLine(
                cx + inner * cos(angle).toFloat(), cy + inner * sin(angle).toFloat(),
                cx + outer * cos(angle).toFloat(), cy + outer * sin(angle).toFloat(),
                tickPaint
            )
        }

        val sweep = sweepAngle * displayed.coerceIn(0f, 1f)
        if (sweep > 0.5f) {
            // Halo: el mismo color, más ancho y translúcido (luz, no degradado).
            haloPaint.strokeWidth = stroke * 1.9f
            haloPaint.color = primary
            haloPaint.alpha = 34
            canvas.drawArc(arcRect, startAngle, sweep, false, haloPaint)
            canvas.drawArc(arcRect, startAngle, sweep, false, arcPaint)
        }

        val endDegrees = startAngle + sweep
        val rad = Math.toRadians(endDegrees.toDouble())
        val knobX = cx + radius * cos(rad).toFloat()
        val knobY = cy + radius * sin(rad).toFloat()
        knobPaint.color = primary
        knobPaint.alpha = 60
        canvas.drawCircle(knobX, knobY, stroke * 0.95f, knobPaint)
        knobPaint.alpha = 255
        knobPaint.color = onSurface
        canvas.drawCircle(knobX, knobY, stroke * 0.42f, knobPaint)

        val textSize = size * 0.24f
        textPaint.textSize = textSize
        textPaint.color = onSurface
        val percent = "${(displayed * 100).roundToInt()}%"
        canvas.drawText(percent, cx, cy + textSize * 0.34f, textPaint)

        labelPaint.textSize = size * 0.10f
        labelPaint.color = onSurface
        labelPaint.alpha = 190
        canvas.drawText(context.getString(R.string.dj_session_energy_label), cx, cy + textSize * 0.95f, labelPaint)
    }

    private companion object {
        const val TICKS = 12
    }
}
