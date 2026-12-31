package code.name.monkey.retromusic.views.wrapped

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

/**
 * Espectro de emociones: una barra horizontal partida en segmentos proporcionales.
 * Cada segmento es un escalón tonal plano del acento (del más fuerte al más tenue), con
 * separaciones de 2 dp. Se despliega de izquierda a derecha al aparecer.
 */
class WrappedMoodSpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val clip = Path()
    private var parts: List<Float> = emptyList()
    private var reveal = 1f
    private var animator: ValueAnimator? = null

    /** Tono del segmento [index] (para que la leyenda use el mismo color). */
    fun colorFor(index: Int, count: Int): Int {
        val p = context.uiPalette()
        val f = if (count <= 1) 1f else 1f - index.toFloat() / count * 0.8f
        return p.step(f)
    }

    fun setParts(percents: List<Float>) {
        val sum = percents.sum().takeIf { it > 0f } ?: 1f
        parts = percents.map { it / sum }
        animator?.cancel()
        if (context.motionEnabled()) {
            reveal = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900L
                startDelay = 150L
                interpolator = DecelerateInterpolator(1.8f)
                addUpdateListener { reveal = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            reveal = 1f
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize((18 * density).toInt(), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (parts.isEmpty()) return
        val r = height / 2f
        clip.reset()
        rect.set(0f, 0f, width * reveal, height.toFloat())
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        val gap = 2 * density
        var x = 0f
        parts.forEachIndexed { i, f ->
            val w = width * f
            paint.color = colorFor(i, parts.size)
            rect.set(x, 0f, (x + w - if (i < parts.lastIndex) gap else 0f).coerceAtLeast(x), height.toFloat())
            canvas.drawRect(rect, paint)
            x += w
        }
        canvas.restore()
    }
}
