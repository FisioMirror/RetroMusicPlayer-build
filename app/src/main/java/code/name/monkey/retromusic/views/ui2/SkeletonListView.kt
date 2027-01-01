package code.name.monkey.retromusic.views.ui2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import kotlin.math.PI
import kotlin.math.sin

/**
 * Esqueleto de carga (placeholders) al estilo de Spotify / YouTube Music: filas con una ficha
 * cuadrada y dos líneas de texto, en bloques planos que "respiran" en ola de arriba abajo.
 * Sin brillo con degradado: solo cambia la opacidad de cada fila con un desfase.
 */
class SkeletonListView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var rows: Int = 5
        set(value) { field = value.coerceIn(1, 12); requestLayout() }

    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var phase = 0f
    private val rowHeight = 68f * d
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1400L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize((rows * rowHeight).toInt(), heightMeasureSpec)
        )
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        syncAnimator()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncAnimator()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    private fun syncAnimator() {
        val run = isAttachedToWindow && isShown && context.motionEnabled()
        if (run && !animator.isStarted) animator.start() else if (!run) animator.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        val p = context.uiPalette()
        val base = p.textPrimary
        val pad = 16f * d
        for (i in 0 until rows) {
            val wave = if (context.motionEnabled()) {
                0.5f + 0.5f * sin(((phase - i * 0.12f) * 2f * PI).toFloat())
            } else 0.5f
            val a = (if (p.isDark) 0.07f else 0.055f) + wave * (if (p.isDark) 0.06f else 0.045f)
            paint.color = base.withAlphaF(a)
            val top = i * rowHeight + 10f * d
            // Ficha (portada / ícono)
            r.set(pad, top, pad + 48f * d, top + 48f * d)
            canvas.drawRoundRect(r, 12f * d, 12f * d, paint)
            // Título y subtítulo con anchos variados para que no se vea mecánico
            val x = pad + 64f * d
            val w = width - x - pad
            val tw = w * (0.55f + 0.3f * ((i * 37) % 10) / 10f)
            r.set(x, top + 8f * d, x + tw, top + 20f * d)
            canvas.drawRoundRect(r, 6f * d, 6f * d, paint)
            r.set(x, top + 30f * d, x + tw * 0.6f, top + 40f * d)
            canvas.drawRoundRect(r, 5f * d, 5f * d, paint)
        }
    }
}
