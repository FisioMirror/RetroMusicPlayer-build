package code.name.monkey.retromusic.views

import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.blendToward

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.themeColorAttr
import com.google.android.material.R as MaterialR
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/**
 * Barras tipo ecualizador en movimiento (inspiradas en el indicador «sonando» de Apple Music
 * y Spotify). Se usan como acento vivo en el DJ, el asistente y los diálogos de progreso.
 */
class EqualizerBarsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var barCount = 5
    private var active = true
    private var phase = 0f
    private var barColor = Color.WHITE
    private var accentColor = Color.WHITE
    private var colorsResolved = false
    private var animator: ValueAnimator? = null

    private val offsets = floatArrayOf(
        0.0f, 1.7f, 0.6f, 2.4f, 1.1f, 3.0f, 0.2f, 2.0f, 1.3f, 2.8f, 0.9f, 1.9f,
        0.4f, 2.2f, 1.5f, 2.6f, 0.8f, 1.2f, 2.9f, 0.5f, 2.1f, 1.4f, 2.5f, 0.7f
    )
    private val speeds = floatArrayOf(
        1.0f, 1.35f, 0.8f, 1.6f, 1.1f, 0.9f, 1.45f, 1.2f, 0.95f, 1.5f, 1.05f, 1.3f,
        0.85f, 1.55f, 1.15f, 0.9f, 1.4f, 1.0f, 1.25f, 1.6f, 0.75f, 1.3f, 1.05f, 1.45f
    )

    val isActive: Boolean get() = active

    /** 0..1: cuánto se mueven las barras. Sigue a la energía de la sesión. */
    private var intensity = 0.8f

    fun setIntensity(value: Float) {
        intensity = value.coerceIn(0.15f, 1f)
        invalidate()
    }

    fun setBarCount(count: Int) {
        val clamped = count.coerceIn(1, offsets.size)
        if (clamped == barCount) return
        barCount = clamped
        invalidate()
    }

    fun setColors(bar: Int, accent: Int) {
        barColor = bar
        accentColor = accent
        colorsResolved = true
        invalidate()
    }

    fun setActive(active: Boolean) {
        if (this.active == active) return
        this.active = active
        if (active) startAnimator() else stopAnimator()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resolveColors()
        if (active) startAnimator()
    }

    override fun onDetachedFromWindow() {
        stopAnimator()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (changedView !== this) return
        if (visibility == VISIBLE && active && isAttachedToWindow) {
            startAnimator()
        } else {
            stopAnimator()
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && active && this.visibility == VISIBLE) {
            startAnimator()
        } else {
            stopAnimator()
        }
    }

    private fun resolveColors() {
        if (colorsResolved) return
        // Lovable-UI-DJ: barras en el acento de Retro Music; la alterna es el mismo tono
        // un poco más suave, nunca el secundario M3 (morado en la paleta base).
        barColor = DjPalette.accent(context)
        accentColor = barColor.blendToward(DjPalette.surface(context), 0.35f)
        colorsResolved = true
    }

    private fun startAnimator() {
        if (animator != null) return
        if (!isAttachedToWindow || visibility != VISIBLE || windowVisibility != VISIBLE) return
        if (!context.motionEnabled()) {
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(0f, 1000f).apply {
            duration = 2600L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                phase = (animation.animatedValue as Float) / 1000f * 12.56637f
                invalidate()
            }
            start()
        }
    }

    private fun stopAnimator() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        resolveColors()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val gap = max(2f * density, w * 0.05f)
        val barWidth = (w - gap * (barCount - 1)) / barCount
        if (barWidth <= 0f) return
        val minHeight = max(3f * density, h * 0.16f)

        for (index in 0 until barCount) {
            val fraction = if (active && context.motionEnabled()) {
                val wave = abs(sin(phase * speeds[index] + offsets[index]))
                0.22f + 0.78f * wave * (0.45f + 0.55f * intensity)
            } else {
                0.28f + 0.12f * ((index * 2) % 3)
            }
            val barHeight = max(minHeight, h * fraction)
            val left = index * (barWidth + gap)
            rect.set(left, h - barHeight, left + barWidth, h)
            paint.color = if (index % 2 == 0) barColor else accentColor
            canvas.drawRoundRect(rect, barWidth / 2f, barWidth / 2f, paint)
        }
    }
}
