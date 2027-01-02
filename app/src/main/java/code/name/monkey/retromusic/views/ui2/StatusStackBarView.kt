package code.name.monkey.retromusic.views.ui2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF

/**
 * Barra apilada de estados (p. ej. coincidencias / revisar / sin coincidencia / excluidas).
 * Colores planos por segmento; al cambiar los valores los segmentos se reacomodan con una
 * transición suave en lugar de saltar. Con todo en cero muestra solo la pista.
 */
class StatusStackBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clip = Path()
    private var colors: IntArray = IntArray(0)
    private var from: FloatArray = FloatArray(0)
    private var to: FloatArray = FloatArray(0)
    private var t = 1f
    private var animator: ValueAnimator? = null

    fun setSegments(values: IntArray, segmentColors: IntArray) {
        val total = values.sum().coerceAtLeast(1).toFloat()
        val next = FloatArray(values.size) { values[it] / total }
        val current = FloatArray(next.size) { i -> lerp(from.getOrElse(i) { 0f }, to.getOrElse(i) { 0f }, t) }
        colors = segmentColors
        from = current
        to = next
        animator?.cancel()
        if (context.motionEnabled() && isLaidOut) {
            t = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 420L
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { t = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            t = 1f
            invalidate()
        }
    }

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize((10 * density).toInt(), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val p = context.uiPalette()
        val r = height / 2f
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        paint.color = p.textPrimary.withAlphaF(if (p.isDark) 0.10f else 0.07f)
        canvas.drawRoundRect(rect, r, r, paint)
        clip.reset()
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        var x = 0f
        val gap = 2 * density
        for (i in to.indices) {
            val f = lerp(from.getOrElse(i) { 0f }, to[i], t)
            val w = width * f
            if (w > 0.5f) {
                paint.color = colors.getOrElse(i) { p.accent }
                rect.set(x, 0f, (x + w - gap).coerceAtLeast(x + 1f), height.toFloat())
                canvas.drawRect(rect, paint)
            }
            x += w
        }
        canvas.restore()
    }
}
