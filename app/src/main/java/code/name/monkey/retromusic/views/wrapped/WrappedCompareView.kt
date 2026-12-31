package code.name.monkey.retromusic.views.wrapped

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.OvershootInterpolator
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import kotlin.math.max

/**
 * "Antes vs. ahora": dos columnas que crecen desde la base con un leve rebote.
 * La anterior en tono tenue, la actual en el acento. Etiquetas de valor encima de cada una.
 */
class WrappedCompareView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private var previous = 0L
    private var current = 0L
    private var previousLabel = ""
    private var currentLabel = ""
    private var previousValue = ""
    private var currentValue = ""
    private var grow = 1f
    private var animator: ValueAnimator? = null

    fun setData(
        previous: Long, current: Long,
        previousLabel: String, currentLabel: String,
        previousValue: String, currentValue: String
    ) {
        this.previous = previous
        this.current = current
        this.previousLabel = previousLabel
        this.currentLabel = currentLabel
        this.previousValue = previousValue
        this.currentValue = currentValue
        contentDescription = "$previousLabel $previousValue, $currentLabel $currentValue"
        animator?.cancel()
        if (context.motionEnabled()) {
            grow = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 800L
                startDelay = 200L
                interpolator = OvershootInterpolator(0.9f)
                addUpdateListener { grow = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            grow = 1f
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
            resolveSize((200 * density).toInt(), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val p = context.uiPalette()
        val maxV = max(1L, max(previous, current)).toFloat()
        val labelH = 22 * density
        val valueH = 26 * density
        val chartTop = valueH
        val chartBottom = height - labelH
        val chartH = chartBottom - chartTop
        val barW = width * 0.22f
        val centers = floatArrayOf(width * 0.32f, width * 0.68f)
        val values = longArrayOf(previous, current)
        val labels = arrayOf(previousLabel, currentLabel)
        val valueTexts = arrayOf(previousValue, currentValue)
        for (i in 0..1) {
            val frac = (values[i] / maxV) * grow
            val top = chartBottom - chartH * frac.coerceAtLeast(0.02f)
            rect.set(centers[i] - barW / 2, top, centers[i] + barW / 2, chartBottom)
            barPaint.color = if (i == 1) p.accent else p.textPrimary.withAlphaF(if (p.isDark) 0.20f else 0.14f)
            canvas.drawRoundRect(rect, 14 * density, 14 * density, barPaint)
            textPaint.typeface = Typeface.DEFAULT_BOLD
            textPaint.textSize = 15 * resources.displayMetrics.scaledDensity
            textPaint.color = if (i == 1) p.textPrimary else p.textSecondary
            canvas.drawText(valueTexts[i], centers[i], top - 8 * density, textPaint)
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = 12 * resources.displayMetrics.scaledDensity
            textPaint.color = p.textSecondary
            canvas.drawText(labels[i], centers[i], height - 4 * density, textPaint)
        }
    }
}
