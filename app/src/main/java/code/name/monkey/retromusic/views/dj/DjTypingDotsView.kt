package code.name.monkey.retromusic.views.dj

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.motionEnabled
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * Lovable-UI-DJ: indicador "el DJ está escribiendo" (tres puntos que saltan en ola, como
 * iMessage / YouTube Music). Colores sólidos del acento; quieto con animaciones reducidas.
 * Sólo anima mientras es visible y está en pantalla.
 */
class DjTypingDotsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var phase = 0f
    private var animator: ValueAnimator? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension(
            resolveSize((36 * d).toInt() + paddingLeft + paddingRight, widthMeasureSpec),
            resolveSize((16 * d).toInt() + paddingTop + paddingBottom, heightMeasureSpec)
        )
    }

    private fun startIfNeeded() {
        if (animator != null || !isShown || !context.motionEnabled()) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1100L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stop() {
        animator?.cancel()
        animator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startIfNeeded()
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown) startIfNeeded() else stop()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = (width - paddingLeft - paddingRight).toFloat()
        val h = (height - paddingTop - paddingBottom).toFloat()
        if (w <= 0f || h <= 0f) return
        val r = max(2f, h * 0.18f)
        val gap = (w - r * 6f) / 2f
        val accent = DjPalette.accent(context)
        for (i in 0 until 3) {
            // Ola: cada punto va 0.18 de ciclo detrás del anterior.
            val t = ((phase - i * 0.18f) % 1f + 1f) % 1f
            val lift = if (t < 0.5f) sin(t * 2f * PI).toFloat() else 0f
            val cx = paddingLeft + r + i * (r * 2f + gap)
            val cy = paddingTop + h / 2f - lift * h * 0.28f
            paint.color = accent
            paint.alpha = (140 + 115 * lift).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, r, paint)
        }
    }
}
