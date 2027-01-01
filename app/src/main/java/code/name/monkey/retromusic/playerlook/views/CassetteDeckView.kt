/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.playerlook.visualizer.VisualizerFrame
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Casete del tema «Casete», homenaje al nombre de la app. La cinta pasa de un carrete a otro
 * según el progreso real (el izquierdo se vacía, el derecho se llena) y cada carrete gira a la
 * velocidad angular que le corresponde por su radio (velocidad lineal de cinta constante).
 * Debajo, un vúmetro analógico con aguja de física masa-muelle alimentado por el visualizador.
 *
 * Gestos: tocar = reproducir/pausar; deslizar = pista siguiente/anterior (el casete sale y
 * entra); mantener presionado a la derecha = avance rápido, a la izquierda = rebobinado.
 */
class CassetteDeckView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface Callbacks {
        fun onTogglePlay()
        fun onSeekBy(deltaMs: Long)
        fun onSkip(next: Boolean)
    }

    var callbacks: Callbacks? = null

    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val scalePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val rect2 = RectF()
    private val srcRect = Rect()
    private val path = Path()

    private var cover: Bitmap? = null
    var title: String = ""
        set(value) {
            field = value
            invalidate()
        }
    var subtitle: String = ""
        set(value) {
            field = value
            invalidate()
        }

    var accent: Int = context.uiPalette().accent
        set(value) {
            field = value
            invalidate()
        }

    /** 0..1 */
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private var playing = false
    private var winding = 0 // -1 rebobina, 1 avanza
    private var leftAngle = 0f
    private var rightAngle = 0f
    private var speed = 0f // factor de velocidad de cinta 0..1 (x6 al bobinar)
    private var needle = 0f
    private var needleVelocity = 0f
    private var levelTarget = 0f
    private var peakHold = 0f
    private var slide = 0f
    private var running = false
    private var lastNanos = 0L

    private var downX = 0f
    private var downY = 0f
    private var longPressFired = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPress = Runnable {
        longPressFired = true
        winding = if (downX > width / 2f) 1 else -1
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        postDelayed(windTick, 0L)
        kick()
    }
    private val windTick = object : Runnable {
        override fun run() {
            if (winding == 0) return
            callbacks?.onSeekBy(if (winding > 0) 5000L else -5000L)
            postDelayed(this, 300L)
        }
    }
    private val frame = Runnable { step() }

    init {
        isClickable = true
    }

    fun setCover(bitmap: Bitmap?) {
        cover = bitmap
        invalidate()
    }

    fun setPlaying(value: Boolean) {
        playing = value
        kick()
    }

    fun submit(frame: VisualizerFrame) {
        levelTarget = (frame.rms * 2.6f).coerceIn(0f, 1f)
        kick()
    }

    fun animateTrackChange(next: Boolean) {
        if (!context.motionEnabled()) return
        slide = if (next) 1f else -1f
        kick()
    }

    private fun kick() {
        if (!isAttachedToWindow) {
            invalidate()
            return
        }
        if (!context.motionEnabled()) {
            needle = levelTarget
            speed = if (playing || winding != 0) 1f else 0f
            slide = 0f
            invalidate()
            return
        }
        if (running) return
        running = true
        lastNanos = System.nanoTime()
        postOnAnimation(frame)
    }

    private fun step() {
        val now = System.nanoTime()
        val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastNanos = now
        var moving = false

        val targetSpeed = when {
            winding != 0 -> 6f
            playing -> 1f
            else -> 0f
        }
        speed += (targetSpeed - speed) * min(1f, 5f * dt)
        if (abs(targetSpeed - speed) < 0.01f) speed = targetSpeed
        if (speed > 0.01f) {
            moving = true
            val dir = if (winding < 0) -1f else 1f
            // Velocidad lineal constante: ω = v / r.
            val tape = TAPE_DEG_PER_SEC * speed * dir
            leftAngle = (leftAngle + tape / reelRadiusFraction(1f - progress) * dt) % 360f
            rightAngle = (rightAngle + tape / reelRadiusFraction(progress) * dt) % 360f
        }

        // Aguja VU: masa-muelle subamortiguado, con retención de pico.
        val target = if (playing) levelTarget else 0f
        val k = 90f
        val c = 11f
        needleVelocity += ((target - needle) * k - needleVelocity * c) * dt
        needle = (needle + needleVelocity * dt).coerceIn(0f, 1.05f)
        peakHold = max(peakHold - 0.35f * dt, needle)
        if (abs(target - needle) > 0.003f || abs(needleVelocity) > 0.01f) moving = true
        levelTarget *= 0.96f

        if (abs(slide) > 0.002f) {
            slide += (0f - slide) * min(1f, 8f * dt)
            moving = true
        } else slide = 0f

        invalidate()
        if (moving || playing) postOnAnimation(frame) else running = false
    }

    private fun reelRadiusFraction(fill: Float): Float = 0.42f + 0.58f * fill.coerceIn(0f, 1f)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        kick()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frame)
        removeCallbacks(longPress)
        removeCallbacks(windTick)
        running = false
        winding = 0
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val p = context.uiPalette()
        val shellW = min(width * 0.92f, height * 0.62f * 1.58f)
        val shellH = shellW / 1.58f
        val left = (width - shellW) / 2f + slide * width
        val top = height * 0.06f
        val corner = shellW * 0.045f

        // Carcasa.
        val shell = p.surface.blendToward(p.textPrimary, if (p.isDark) 0.12f else 0.07f)
        fill.color = shell
        rect.set(left, top, left + shellW, top + shellH)
        canvas.drawRoundRect(rect, corner, corner, fill)
        line.color = p.hairline
        line.strokeWidth = density
        canvas.drawRoundRect(rect, corner, corner, line)

        // Tornillos.
        fill.color = p.textSecondary.withAlphaF(0.45f)
        val sr = shellW * 0.012f
        val inset = shellW * 0.035f
        for ((sx, sy) in listOf(
            left + inset to top + inset,
            left + shellW - inset to top + inset,
            left + inset to top + shellH - inset,
            left + shellW - inset to top + shellH - inset
        )) canvas.drawCircle(sx, sy, sr, fill)

        // Etiqueta con el color de la portada (plano) y la carátula a la izquierda.
        val labelL = left + shellW * 0.07f
        val labelT = top + shellH * 0.08f
        val labelR = left + shellW * 0.93f
        val labelB = top + shellH * 0.64f
        fill.color = accent.blendToward(p.surface, if (p.isDark) 0.55f else 0.70f)
        rect.set(labelL, labelT, labelR, labelB)
        canvas.drawRoundRect(rect, corner * 0.6f, corner * 0.6f, fill)
        // Franja superior de la etiqueta (banda de color sólido, típica de los casetes).
        fill.color = accent
        rect2.set(labelL, labelT + (labelB - labelT) * 0.05f, labelR, labelT + (labelB - labelT) * 0.14f)
        canvas.drawRect(rect2, fill)

        val thumb = (labelB - labelT) * 0.30f
        val thumbL = labelL + shellW * 0.025f
        val thumbT = labelT + (labelB - labelT) * 0.20f
        cover?.let { bmp ->
            val side = min(bmp.width, bmp.height)
            srcRect.set((bmp.width - side) / 2, (bmp.height - side) / 2, (bmp.width + side) / 2, (bmp.height + side) / 2)
            rect2.set(thumbL, thumbT, thumbL + thumb, thumbT + thumb)
            canvas.drawBitmap(bmp, srcRect, rect2, bitmapPaint)
        }
        val textL = thumbL + thumb + shellW * 0.025f
        val textW = labelR - textL - shellW * 0.08f
        val onLabel = if (p.isDark) Color.WHITE else Color.BLACK
        titlePaint.color = onLabel
        titlePaint.textSize = shellH * 0.072f
        subPaint.color = onLabel.withAlphaF(0.72f)
        subPaint.textSize = shellH * 0.058f
        val t = TextUtils.ellipsize(title, titlePaint, max(10f, textW), TextUtils.TruncateAt.END)
        val s = TextUtils.ellipsize(subtitle, subPaint, max(10f, textW), TextUtils.TruncateAt.END)
        canvas.drawText(t, 0, t.length, textL, thumbT + titlePaint.textSize, titlePaint)
        canvas.drawText(s, 0, s.length, textL, thumbT + titlePaint.textSize + subPaint.textSize * 1.35f, subPaint)
        // Lado A.
        titlePaint.textSize = shellH * 0.09f
        canvas.drawText("A", labelR - shellW * 0.06f, thumbT + titlePaint.textSize, titlePaint)

        // Ventana de la cinta.
        val winL = left + shellW * 0.24f
        val winR = left + shellW * 0.76f
        val winT = labelT + (labelB - labelT) * 0.56f
        val winB = labelB - (labelB - labelT) * 0.08f
        fill.color = if (p.isDark) Color.rgb(10, 10, 12) else Color.rgb(36, 36, 40)
        rect.set(winL, winT, winR, winB)
        canvas.drawRoundRect(rect, (winB - winT) / 2f, (winB - winT) / 2f, fill)

        val reelY = (winT + winB) / 2f
        val maxR = (winB - winT) * 0.46f
        val leftX = winL + (winB - winT) * 0.55f
        val rightX = winR - (winB - winT) * 0.55f
        drawReel(canvas, leftX, reelY, maxR, 1f - progress, leftAngle, p.surface)
        drawReel(canvas, rightX, reelY, maxR, progress, rightAngle, p.surface)

        // Base trapezoidal con los orificios del cabezal.
        val baseT = top + shellH * 0.76f
        path.reset()
        path.moveTo(left + shellW * 0.2f, top + shellH)
        path.lineTo(left + shellW * 0.26f, baseT)
        path.lineTo(left + shellW * 0.74f, baseT)
        path.lineTo(left + shellW * 0.8f, top + shellH)
        path.close()
        fill.color = shell.blendToward(p.textPrimary, 0.06f)
        canvas.drawPath(path, fill)
        fill.color = p.surface.blendToward(Color.BLACK, 0.25f)
        val holeY = (baseT + top + shellH) / 2f
        for (f in floatArrayOf(0.33f, 0.44f, 0.56f, 0.67f)) {
            canvas.drawCircle(left + shellW * f, holeY, shellH * 0.028f, fill)
        }

        drawVuMeter(canvas, p, top + shellH + height * 0.05f)
    }

    private fun drawReel(canvas: Canvas, x: Float, y: Float, maxR: Float, amount: Float, angle: Float, surface: Int) {
        // Cinta enrollada (marrón óxido oscuro, plano).
        val packR = maxR * reelRadiusFraction(amount)
        fill.color = Color.rgb(58, 44, 36)
        canvas.drawCircle(x, y, packR, fill)
        // Cubo con dientes que gira.
        val hub = maxR * 0.38f
        fill.color = surface
        canvas.drawCircle(x, y, hub, fill)
        line.color = Color.BLACK.withAlphaF(0.45f)
        line.strokeWidth = max(1.5f, density * 1.6f)
        for (i in 0 until 6) {
            val a = Math.toRadians((angle + i * 60f).toDouble())
            val ix = x + (cos(a) * hub * 0.45f).toFloat()
            val iy = y + (sin(a) * hub * 0.45f).toFloat()
            val ox = x + (cos(a) * hub * 0.92f).toFloat()
            val oy = y + (sin(a) * hub * 0.92f).toFloat()
            canvas.drawLine(ix, iy, ox, oy, line)
        }
        fill.color = Color.BLACK.withAlphaF(0.55f)
        canvas.drawCircle(x, y, hub * 0.28f, fill)
    }

    private fun drawVuMeter(canvas: Canvas, p: code.name.monkey.retromusic.extensions.UiPalette, top: Float) {
        val h = height - top - height * 0.03f
        if (h < density * 40f) return
        val w = min(width * 0.72f, h * 2.1f)
        val l = (width - w) / 2f
        rect.set(l, top, l + w, top + h)
        fill.color = p.tint
        canvas.drawRoundRect(rect, density * 16f, density * 16f, fill)
        line.color = p.hairline
        line.strokeWidth = density
        canvas.drawRoundRect(rect, density * 16f, density * 16f, line)

        val cx = l + w / 2f
        val cy = top + h * 0.92f
        val r = min(w * 0.42f, h * 0.78f)
        val start = -140f
        val sweep = 100f
        // Escala: zona normal en tono de texto, zona roja (+) con el tono de error sobrio.
        line.strokeWidth = density * 2f
        rect2.set(cx - r, cy - r, cx + r, cy + r)
        line.color = p.textSecondary
        canvas.drawArc(rect2, start, sweep * 0.72f, false, line)
        line.color = code.name.monkey.retromusic.extensions.UiTones.ERROR
        canvas.drawArc(rect2, start + sweep * 0.72f, sweep * 0.28f, false, line)
        line.strokeWidth = density * 1.2f
        scalePaint.textSize = h * 0.12f
        scalePaint.color = p.textSecondary
        val marks = listOf("-20", "-10", "-5", "0", "+3")
        for ((i, m) in marks.withIndex()) {
            val f = i / (marks.size - 1f)
            val a = Math.toRadians((start + sweep * f).toDouble())
            val x1 = cx + (cos(a) * r).toFloat()
            val y1 = cy + (sin(a) * r).toFloat()
            val x2 = cx + (cos(a) * (r - density * 8f)).toFloat()
            val y2 = cy + (sin(a) * (r - density * 8f)).toFloat()
            line.color = if (f > 0.72f) code.name.monkey.retromusic.extensions.UiTones.ERROR else p.textSecondary
            canvas.drawLine(x1, y1, x2, y2, line)
            val tx = cx + (cos(a) * (r - density * 20f)).toFloat()
            val ty = cy + (sin(a) * (r - density * 20f)).toFloat()
            canvas.drawText(m, tx, ty, scalePaint)
        }
        scalePaint.textSize = h * 0.13f
        scalePaint.color = p.textPrimary
        canvas.drawText("VU", cx, cy - r * 0.35f, scalePaint)

        // Pico retenido (marca fina) y aguja.
        val peakA = Math.toRadians((start + sweep * peakHold.coerceIn(0f, 1f)).toDouble())
        line.color = accent.withAlphaF(0.5f)
        line.strokeWidth = density * 1.5f
        canvas.drawLine(
            cx + (cos(peakA) * r * 0.86f).toFloat(), cy + (sin(peakA) * r * 0.86f).toFloat(),
            cx + (cos(peakA) * r * 0.98f).toFloat(), cy + (sin(peakA) * r * 0.98f).toFloat(), line
        )
        val a = Math.toRadians((start + sweep * needle.coerceIn(0f, 1.05f)).toDouble())
        line.color = accent
        line.strokeWidth = density * 2.2f
        canvas.drawLine(cx, cy, cx + (cos(a) * r * 0.96f).toFloat(), cy + (sin(a) * r * 0.96f).toFloat(), line)
        fill.color = p.textPrimary
        canvas.drawCircle(cx, cy, density * 5f, fill)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                longPressFired = false
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (hypot(dx, dy) > touchSlop) {
                    removeCallbacks(longPress)
                    if (abs(dx) > abs(dy)) parent?.requestDisallowInterceptTouchEvent(true)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                val dx = event.x - downX
                val dy = event.y - downY
                if (longPressFired) {
                    winding = 0
                    removeCallbacks(windTick)
                    kick()
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    if (abs(dx) > width * 0.2f && abs(dx) > abs(dy)) {
                        val next = dx < 0
                        callbacks?.onSkip(next)
                        animateTrackChange(next)
                    } else if (hypot(dx, dy) < touchSlop) {
                        performClick()
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        callbacks?.onTogglePlay()
        return true
    }

    private companion object {
        /** Grados por segundo de un carrete a radio completo con velocidad de cinta normal. */
        const val TAPE_DEG_PER_SEC = 150f
    }
}
