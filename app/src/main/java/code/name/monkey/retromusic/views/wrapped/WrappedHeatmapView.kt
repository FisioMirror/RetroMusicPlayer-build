package code.name.monkey.retromusic.views.wrapped

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import kotlin.math.max

/**
 * Mapa de calor 7×24 dibujado en canvas (más liviano que 168 vistas).
 *
 * - Escala tonal plana del acento (5 escalones, sin degradados continuos).
 * - Entrada en "ola" diagonal: las celdas aparecen de arriba-izquierda a abajo-derecha.
 * - Tocar o arrastrar sobre una celda la resalta y avisa por [onCellSelected] (día, hora,
 *   reproducciones), con tick háptico; la actividad muestra el detalle en texto.
 * - Accesibilidad: la vista expone un resumen en [contentDescription]; el detalle por celda
 *   también se anuncia en el texto que actualiza la actividad (live region).
 *
 * [dayOfWeek] sigue Calendar: 1 = domingo … 7 = sábado. Se dibuja empezando en lunes.
 */
class WrappedHeatmapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val rect = RectF()

    private var cells: Map<Pair<Int, Int>, Int> = emptyMap()
    private var maxPlays = 1
    private var reveal = 1f
    private var animator: ValueAnimator? = null
    private var selected: Pair<Int, Int>? = null

    /** Orden de filas: lunes primero (convención local). */
    private val rowDays = intArrayOf(2, 3, 4, 5, 6, 7, 1)
    var dayLabels: Array<String> = arrayOf("lun", "mar", "mié", "jue", "vie", "sáb", "dom")

    var onCellSelected: ((dayOfWeek: Int, hour: Int, plays: Int) -> Unit)? = null

    private val labelW get() = 30 * density
    private val hourLabelH get() = 16 * density

    fun setData(cells: Map<Pair<Int, Int>, Int>, maxPlays: Int, animate: Boolean = true) {
        this.cells = cells
        this.maxPlays = max(1, maxPlays)
        selected = null
        animator?.cancel()
        if (animate && context.motionEnabled()) {
            reveal = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 900L
                startDelay = 120L
                interpolator = DecelerateInterpolator(1.6f)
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
        val w = getDefaultSize(suggestedMinimumWidth, widthMeasureSpec)
        val cell = (w - paddingLeft - paddingRight - labelW) / 24f
        val h = paddingTop + paddingBottom + hourLabelH + cell * 7f
        setMeasuredDimension(w, h.toInt())
    }

    private fun level(plays: Int): Int {
        if (plays <= 0) return 0
        val f = plays.toFloat() / maxPlays
        return when {
            f > 0.8f -> 4
            f > 0.55f -> 3
            f > 0.3f -> 2
            else -> 1
        }
    }

    override fun onDraw(canvas: Canvas) {
        val p = context.uiPalette()
        val cell = (width - paddingLeft - paddingRight - labelW) / 24f
        val gap = max(1.5f * density, cell * 0.12f)
        val radius = cell * 0.22f
        labelPaint.textSize = 9.5f * resources.displayMetrics.scaledDensity
        labelPaint.color = p.textSecondary

        // Horas guía (0, 6, 12, 18).
        for (h in intArrayOf(0, 6, 12, 18)) {
            val x = paddingLeft + labelW + h * cell
            canvas.drawText(String.format("%02d", h), x, paddingTop + hourLabelH * 0.75f, labelPaint)
        }
        val top0 = paddingTop + hourLabelH
        val diagMax = 6f + 23f
        rowDays.forEachIndexed { row, day ->
            val y = top0 + row * cell
            canvas.drawText(dayLabels.getOrElse(row) { "" }, paddingLeft.toFloat(), y + cell * 0.7f, labelPaint)
            for (hour in 0..23) {
                val plays = cells[day to hour] ?: 0
                val lvl = level(plays)
                val local = ((reveal * 1.6f) - (row + hour) / diagMax * 0.6f).coerceIn(0f, 1f)
                val base = if (lvl == 0) p.textPrimary.withAlphaF(if (p.isDark) 0.06f else 0.05f) else p.step(0.25f + 0.1875f * lvl)
                cellPaint.color = base
                cellPaint.alpha = (android.graphics.Color.alpha(base) * local).toInt()
                val inset = gap / 2 + (1f - local) * cell * 0.25f
                val x = paddingLeft + labelW + hour * cell
                rect.set(x + inset, y + inset, x + cell - inset, y + cell - inset)
                canvas.drawRoundRect(rect, radius, radius, cellPaint)
                if (selected == (day to hour)) {
                    selPaint.color = p.textPrimary
                    selPaint.strokeWidth = 1.5f * density
                    rect.set(x + gap / 4, y + gap / 4, x + cell - gap / 4, y + cell - gap / 4)
                    canvas.drawRoundRect(rect, radius, radius, selPaint)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val cell = (width - paddingLeft - paddingRight - labelW) / 24f
                val hour = ((event.x - paddingLeft - labelW) / cell).toInt()
                val row = ((event.y - paddingTop - hourLabelH) / cell).toInt()
                if (hour in 0..23 && row in 0..6) {
                    val key = rowDays[row] to hour
                    if (key != selected) {
                        selected = key
                        hapticTick()
                        onCellSelected?.invoke(key.first, key.second, cells[key] ?: 0)
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}
