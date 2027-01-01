package code.name.monkey.retromusic.views.dj

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.DjMotionTokens
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.extensions.djBestOnColor
import code.name.monkey.retromusic.extensions.motionEnabled
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Curva de energía de la sesión DJ (Lovable-UI-DJ), pase 2.
 *
 * - Un punto por canción unido con una curva suave y separadores entre bloques.
 * - Se "dibuja" de izquierda a derecha al cambiar la mezcla.
 * - Lo ya sonado va en acento pleno y lo que viene atenuado (como la barra de progreso
 *   de Spotify / Apple Music); el cabezal se desliza con una curva tipo spring.
 * - Mientras suena, un anillo "ping" sale del cabezal (se apaga con animaciones reducidas).
 * - Se puede arrastrar el dedo para explorar la mezcla: aparece una etiqueta "n / N" con
 *   vibración suave en cada canción, y al soltar se llama a [onScrubSelect].
 *
 * Todo en colores sólidos del acento de Retro (contraste corregido por modo); sin degradados.
 */
class EnergyCurveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** Se llama al soltar el dedo tras explorar la curva, con el índice de la canción. */
    var onScrubSelect: ((Int) -> Unit)? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var values: FloatArray = FloatArray(0)
    private var boundaries: IntArray = IntArray(0)
    private var highlight = -1
    private var headPos = -1f
    private var reveal = 1f
    private var playing = false
    private var pingPhase = 0f
    private var scrubIndex = -1

    private var revealAnimator: ValueAnimator? = null
    private var headAnimator: ValueAnimator? = null
    private var pingAnimator: ValueAnimator? = null

    private val linePath = Path()
    private val fillPath = Path()
    private val partial = Path()
    private val played = Path()
    private val measure = PathMeasure()
    private val labelRect = RectF()

    private val density = resources.displayMetrics.density
    private val padX get() = 8f * density
    private val padTop get() = 22f * density
    private val padBottom get() = 6f * density

    /**
     * @param energies energía 0..1 por canción, en orden de la mezcla.
     * @param blockStarts índices donde empieza cada bloque (sin el 0).
     */
    fun setCurve(energies: List<Float>, blockStarts: List<Int>, animate: Boolean = true) {
        values = energies.map { it.coerceIn(0f, 1f) }.toFloatArray()
        boundaries = blockStarts.filter { it in 1 until energies.size }.toIntArray()
        highlight = highlight.coerceAtMost(values.size - 1)
        headPos = highlight.toFloat()
        contentDescription = if (values.isEmpty()) null else context.getString(
            R.string.dj_ui_curve_description,
            values.size,
            (values.average() * 100).roundToInt()
        )
        revealAnimator?.cancel()
        if (!animate || !context.motionEnabled() || values.size < 2) {
            reveal = 1f
            invalidate()
            return
        }
        revealAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            interpolator = DjMotionTokens.enter
            addUpdateListener {
                reveal = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Resalta la canción [index] (la que suena). -1 = ninguna. El cabezal se desliza. */
    fun setHighlight(index: Int) {
        val target = index.coerceAtMost(values.size - 1)
        if (target == highlight) return
        val from = if (headPos < 0f) target.toFloat() else headPos
        highlight = target
        headAnimator?.cancel()
        if (target < 0 || !context.motionEnabled() || !isLaidOut) {
            headPos = target.toFloat()
            invalidate()
            return
        }
        headAnimator = ValueAnimator.ofFloat(from, target.toFloat()).apply {
            duration = DjMotionTokens.SPATIAL_MS
            interpolator = DjMotionTokens.spatial
            addUpdateListener {
                headPos = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Anillo "en el aire" alrededor del cabezal mientras suena. */
    fun setPlaying(isPlaying: Boolean) {
        if (playing == isPlaying) return
        playing = isPlaying
        pingAnimator?.cancel()
        pingAnimator = null
        if (isPlaying && context.motionEnabled()) {
            pingAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                interpolator = DjMotionTokens.effects
                addUpdateListener {
                    pingPhase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        revealAnimator?.cancel()
        headAnimator?.cancel()
        pingAnimator?.cancel()
        revealAnimator = null
        headAnimator = null
        pingAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (playing) {
            playing = false
            setPlaying(true)
        }
    }

    private fun xAt(i: Float): Float {
        val step = (width - padX * 2f) / max(1, values.size - 1)
        return padX + step * i
    }

    private fun yAt(i: Int): Float {
        val usableH = height - padTop - padBottom
        return padTop + usableH * (1f - values[i])
    }

    /** y interpolado entre dos canciones para el cabezal en tránsito. */
    private fun yAtF(pos: Float): Float {
        val i = pos.toInt().coerceIn(0, values.size - 1)
        val j = (i + 1).coerceAtMost(values.size - 1)
        val t = pos - i
        return yAt(i) + (yAt(j) - yAt(i)) * t
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (values.size < 2 || onScrubSelect == null) return super.onTouchEvent(event)
        val step = (width - padX * 2f) / (values.size - 1)
        val idx = ((event.x - padX) / step).roundToInt().coerceIn(0, values.size - 1)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                scrubIndex = idx
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (idx != scrubIndex) {
                    scrubIndex = idx
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val selected = scrubIndex
                scrubIndex = -1
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                if (selected >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    performClick()
                    onScrubSelect?.invoke(selected)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                scrubIndex = -1
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val accent = DjPalette.accent(context)
        val onSurface = DjPalette.onSurface(context)
        val surface = DjPalette.surface(context)
        val usableH = h - padTop - padBottom

        // Rejilla horizontal muy tenue (25/50/75 %).
        gridPaint.strokeWidth = 1f * density
        gridPaint.color = onSurface
        gridPaint.alpha = 20
        for (q in 1..3) {
            val y = padTop + usableH * (1f - q / 4f)
            canvas.drawLine(padX, y, w - padX, y, gridPaint)
        }

        if (values.size < 2) {
            gridPaint.alpha = 60
            val y = padTop + usableH * 0.5f
            canvas.drawLine(padX, y, w - padX, y, gridPaint)
            return
        }

        // Separadores de bloque (discontinuos cortos).
        gridPaint.alpha = 60
        for (b in boundaries) {
            val bx = (xAt(b - 1f) + xAt(b.toFloat())) / 2f
            var y = padTop
            while (y < h - padBottom) {
                canvas.drawLine(bx, y, bx, (y + 3f * density).coerceAtMost(h - padBottom), gridPaint)
                y += 6f * density
            }
        }

        linePath.reset()
        linePath.moveTo(xAt(0f), yAt(0))
        for (i in 1 until values.size) {
            val px = xAt(i - 1f)
            val py = yAt(i - 1)
            val cx = xAt(i.toFloat())
            val cy = yAt(i)
            val mid = (px + cx) / 2f
            linePath.cubicTo(mid, py, mid, cy, cx, cy)
        }

        measure.setPath(linePath, false)
        val length = measure.length
        partial.reset()
        measure.getSegment(0f, length * reveal, partial, true)
        val revealX = padX + (w - padX * 2f) * reveal

        // Área bajo la curva: acento translúcido plano.
        fillPath.reset()
        fillPath.addPath(partial)
        fillPath.lineTo(revealX, h - padBottom)
        fillPath.lineTo(xAt(0f), h - padBottom)
        fillPath.close()
        fillPaint.color = accent
        fillPaint.alpha = if (DjPalette.isDark(context)) 40 else 30
        canvas.drawPath(fillPath, fillPaint)

        // Trazo: lo que viene atenuado, lo ya sonado en acento pleno.
        val stroke = max(2.2f * density, h * 0.034f)
        linePaint.strokeWidth = stroke
        linePaint.color = accent
        val hasHead = headPos >= 0f
        linePaint.alpha = if (hasHead) 110 else 255
        canvas.drawPath(partial, linePaint)
        if (hasHead) {
            val headX = xAt(headPos).coerceAtMost(revealX)
            played.reset()
            // Proporción aproximada por x: suficiente porque x avanza monótono en la curva.
            val frac = ((headX - padX) / (w - padX * 2f)).coerceIn(0f, 1f)
            measure.getSegment(0f, length * frac, played, true)
            linePaint.alpha = 255
            canvas.drawPath(played, linePaint)
        }

        val r = 2.6f * density
        val headIdx = headPos.roundToInt()
        for (i in values.indices) {
            val px = xAt(i.toFloat())
            if (px > revealX + 0.5f) break
            dotPaint.color = accent
            dotPaint.alpha = if (!hasHead || i <= headIdx) 255 else 130
            canvas.drawCircle(px, yAt(i), r, dotPaint)
        }

        // Cabezal: línea vertical fina + punto con aro de superficie + ping "en vivo".
        if (hasHead && xAt(headPos) <= revealX + 0.5f) {
            val hx = xAt(headPos)
            val hy = yAtF(headPos)
            gridPaint.color = accent
            gridPaint.alpha = 90
            canvas.drawLine(hx, padTop - 6f * density, hx, h - padBottom, gridPaint)
            if (playing && pingAnimator != null) {
                ringPaint.color = accent
                ringPaint.strokeWidth = 1.5f * density
                ringPaint.alpha = ((1f - pingPhase) * 150).roundToInt()
                canvas.drawCircle(hx, hy, r * (1.6f + pingPhase * 3.4f), ringPaint)
            }
            dotPaint.alpha = 255
            dotPaint.color = surface
            canvas.drawCircle(hx, hy, r * 2.4f, dotPaint)
            dotPaint.color = accent
            canvas.drawCircle(hx, hy, r * 1.7f, dotPaint)
        }

        // Exploración con el dedo: etiqueta "n / N" flotante.
        if (scrubIndex >= 0) {
            val sx = xAt(scrubIndex.toFloat())
            val sy = yAt(scrubIndex)
            gridPaint.color = onSurface
            gridPaint.alpha = 120
            canvas.drawLine(sx, padTop, sx, h - padBottom, gridPaint)
            dotPaint.color = onSurface
            dotPaint.alpha = 255
            canvas.drawCircle(sx, sy, r * 2f, dotPaint)

            val label = "${scrubIndex + 1} / ${values.size}"
            labelPaint.textSize = 11f * density
            labelPaint.color = accent.djBestOnColor()
            val tw = labelPaint.measureText(label)
            val lw = tw + 14f * density
            val lh = 18f * density
            val cx = sx.coerceIn(lw / 2f, w - lw / 2f)
            labelRect.set(cx - lw / 2f, 0f, cx + lw / 2f, lh)
            labelBg.color = accent
            canvas.drawRoundRect(labelRect, lh / 2f, lh / 2f, labelBg)
            val baseline = labelRect.centerY() - (labelPaint.descent() + labelPaint.ascent()) / 2f
            canvas.drawText(label, cx, baseline, labelPaint)
        }
    }
}
