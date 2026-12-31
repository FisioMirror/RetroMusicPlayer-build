package code.name.monkey.retromusic.views.wrapped

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fondo vivo de las tarjetas hero del Replay: anillos concéntricos que giran despacio y
 * "luces" (puntos) que orbitan y laten, todo en el acento con alfa bajo y colores planos.
 * Inspirado en los fondos animados de Apple Music Replay, pero sobrio (sin degradados).
 *
 * [style] cambia la composición por página para que cada una tenga personalidad propia.
 * Se pausa al salir de la ventana y queda estático con movimiento reducido.
 */
class WrappedAmbientView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Style { RINGS, ORBIT, WAVES, GRID }

    private val density = resources.displayMetrics.density
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var animator: ValueAnimator? = null

    var style: Style = Style.RINGS
        set(value) {
            field = value; invalidate()
        }

    /** Intensidad 0–1 (p. ej. según energía o minutos del período). */
    var intensity: Float = 0.6f
        set(value) {
            field = value.coerceIn(0f, 1f); invalidate()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!context.motionEnabled()) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 14_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val p = context.uiPalette()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val a = 0.10f + 0.10f * intensity
        val angle = (t * 2 * PI).toFloat()
        when (style) {
            Style.RINGS -> {
                val cx = w * 0.86f
                val cy = h * 0.18f
                ringPaint.strokeWidth = 1.5f * density
                for (i in 1..5) {
                    val pulse = 1f + 0.04f * sin(angle * 2 + i)
                    ringPaint.color = p.accent.withAlphaF(a * (1.1f - i * 0.16f))
                    canvas.drawCircle(cx, cy, i * 34 * density * pulse, ringPaint)
                }
                drawLights(canvas, p.accent, cx, cy, 70 * density, 3, angle, a)
            }
            Style.ORBIT -> {
                val cx = w * 0.82f
                val cy = h * 0.5f
                ringPaint.strokeWidth = 1.2f * density
                ringPaint.color = p.accent.withAlphaF(a)
                canvas.drawCircle(cx, cy, 56 * density, ringPaint)
                canvas.drawCircle(cx, cy, 96 * density, ringPaint)
                drawLights(canvas, p.accent, cx, cy, 56 * density, 2, angle * 1.4f, a * 2)
                drawLights(canvas, p.accent, cx, cy, 96 * density, 3, -angle, a * 1.6f)
            }
            Style.WAVES -> {
                ringPaint.strokeWidth = 2f * density
                for (k in 0..2) {
                    ringPaint.color = p.accent.withAlphaF(a * (1f - k * 0.25f))
                    var prevX = 0f
                    var prevY = h * 0.78f
                    val steps = 36
                    for (s in 1..steps) {
                        val x = w * s / steps
                        val y = h * (0.70f + k * 0.08f) +
                            sin(x / w * 2 * PI.toFloat() * 1.5f + angle + k) * 10 * density * (0.6f + intensity)
                        canvas.drawLine(prevX, prevY, x, y, ringPaint)
                        prevX = x; prevY = y
                    }
                }
            }
            Style.GRID -> {
                val step = 22 * density
                var y = step
                var row = 0
                while (y < h) {
                    var x = w * 0.45f
                    var col = 0
                    while (x < w) {
                        val phase = sin(angle * 2 + row * 0.6f + col * 0.45f)
                        dotPaint.color = p.accent.withAlphaF((a * 1.4f) * (0.4f + 0.6f * ((phase + 1f) / 2f)))
                        canvas.drawCircle(x, y, 2.2f * density, dotPaint)
                        x += step; col++
                    }
                    y += step; row++
                }
            }
        }
    }

    private fun drawLights(
        canvas: Canvas, color: Int, cx: Float, cy: Float, r: Float, n: Int, angle: Float, a: Float
    ) {
        for (i in 0 until n) {
            val ang = angle + (i * 2 * PI / n).toFloat()
            val x = cx + cos(ang) * r
            val y = cy + sin(ang) * r
            val beat = 0.6f + 0.4f * ((sin(angle * 3 + i) + 1f) / 2f)
            dotPaint.color = color.withAlphaF((a * 2.2f * beat).coerceAtMost(0.6f))
            canvas.drawCircle(x, y, 3.2f * density * beat, dotPaint)
            dotPaint.color = color.withAlphaF((a * 0.6f * beat).coerceAtMost(0.25f))
            canvas.drawCircle(x, y, 9f * density * beat, dotPaint)
        }
    }
}
