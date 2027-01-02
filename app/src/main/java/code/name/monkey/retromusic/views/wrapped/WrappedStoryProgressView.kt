package code.name.monkey.retromusic.views.wrapped

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF

/**
 * Barra segmentada estilo "historias" (Spotify Wrapped / Instagram): un segmento por página,
 * los anteriores llenos, el actual se llena con [progress] (0–1) y los siguientes vacíos.
 * Colores planos del acento Retro; sin degradados.
 */
class WrappedStoryProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    var segments: Int = 1
        set(value) {
            field = value.coerceAtLeast(1); invalidate()
        }

    var current: Int = 0
        set(value) {
            field = value.coerceIn(0, segments - 1); invalidate()
        }

    /** Avance del segmento actual (0–1). */
    var progress: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f); invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        resolveColors()
    }

    fun resolveColors() {
        val p = context.uiPalette()
        trackPaint.color = p.textPrimary.withAlphaF(if (p.isDark) 0.18f else 0.12f)
        fillPaint.color = p.accent
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = (4 * density).toInt()
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val gap = 4 * density
        val total = width - paddingLeft - paddingRight
        val segW = (total - gap * (segments - 1)) / segments
        val r = height / 2f
        for (i in 0 until segments) {
            val left = paddingLeft + i * (segW + gap)
            rect.set(left, 0f, left + segW, height.toFloat())
            canvas.drawRoundRect(rect, r, r, trackPaint)
            val fill = when {
                i < current -> 1f
                i == current -> progress
                else -> 0f
            }
            if (fill > 0f) {
                rect.set(left, 0f, left + segW * fill, height.toFloat())
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
        }
    }
}
