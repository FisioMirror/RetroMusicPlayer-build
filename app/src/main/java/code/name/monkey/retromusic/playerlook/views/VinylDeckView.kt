/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.extensions.withAlphaF
import code.name.monkey.retromusic.playerlook.VisualizerLookStyle
import code.name.monkey.retromusic.playerlook.visualizer.VisualizerFrame
import code.name.monkey.retromusic.playerlook.visualizer.VisualizerRenderer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Tocadiscos del tema «Vinilo»: disco con surcos y brillo fijo, etiqueta con la portada que
 * gira, brazo que entra al reproducir y avanza con el progreso, y anillo de espectro alrededor.
 *
 * Física: el plato acelera y frena como uno real (arranque corto, frenado más largo).
 * Gestos: tocar = reproducir/pausar; girar el disco con el dedo = «scratch» para buscar
 * (una vuelta = [MS_PER_TURN]); deslizar fuera del disco = pista siguiente/anterior.
 * Colores planos, sin degradados. Respeta movimiento reducido (sin giro ni inercias).
 */
class VinylDeckView @JvmOverloads constructor(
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
    private val renderer = VisualizerRenderer(density).apply { style = VisualizerLookStyle.BARS }

    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val spindlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val armPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val armFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bubbleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 14f * resources.displayMetrics.scaledDensity
        isFakeBoldText = true
    }
    private val arc = RectF()
    private val shaderMatrix = Matrix()

    private var cover: Bitmap? = null
    private var shader: BitmapShader? = null

    /** Color de acento a usar (lo actualiza el tema con el de la portada o el de Retro). */
    var accent: Int = context.uiPalette().accent
        set(value) {
            field = value
            renderer.color = value
            invalidate()
        }

    var secondsPerTurn: Float = 6f
    var scratchEnabled: Boolean = true
    var visualizerIntensity: Float
        get() = renderer.intensity
        set(value) {
            renderer.intensity = value
        }

    private var playing = false
    /** Progreso 0..1 para la posición del brazo. */
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            kick()
        }

    private var angle = 0f
    private var velocity = 0f // grados por segundo
    private var armAngle = ARM_REST
    private var lastFrameNanos = 0L
    private var running = false
    private var slide = 0f // desplazamiento horizontal al cambiar de pista (-1..1)
    private var slideTarget = 0f

    // Gesto
    private var touching = false
    private var scratching = false
    private var downX = 0f
    private var downY = 0f
    private var lastTouchAngle = 0f
    private var scratchDegrees = 0f
    private var lastHapticSecond = 0L
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val frameCallback = Runnable { step() }

    init {
        isClickable = true
        renderer.color = accent
        renderer.opacity = 0.9f
    }

    fun setCover(bitmap: Bitmap?) {
        cover = bitmap
        shader = bitmap?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        labelPaint.shader = shader
        invalidate()
    }

    fun setPlaying(value: Boolean) {
        playing = value
        if (!context.motionEnabled()) {
            velocity = 0f
            armAngle = if (value) armTarget() else ARM_REST
            invalidate()
            return
        }
        kick()
    }

    fun submit(frame: VisualizerFrame) {
        renderer.submit(frame)
        if (context.motionEnabled()) kick() else {
            renderer.snap()
            invalidate()
        }
    }

    /** Animación de cambio de pista: el disco sale hacia un lado y entra desde el otro. */
    fun animateTrackChange(next: Boolean) {
        if (!context.motionEnabled()) return
        slide = if (next) 1f else -1f
        slideTarget = 0f
        kick()
    }

    private fun armTarget(): Float = ARM_START + (ARM_END - ARM_START) * progress

    private fun kick() {
        if (running || !isAttachedToWindow) {
            invalidate()
            return
        }
        running = true
        lastFrameNanos = System.nanoTime()
        postOnAnimation(frameCallback)
    }

    private fun step() {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastFrameNanos = now
        var moving = false

        if (!touching) {
            val targetV = if (playing) 360f / secondsPerTurn.coerceAtLeast(0.5f) else 0f
            // Arranque ~0,5 s; frenado ~1,2 s, como un plato con tracción por correa.
            val rate = if (targetV > velocity) 4.5f else 2.2f
            velocity += (targetV - velocity) * min(1f, rate * dt)
            if (abs(targetV - velocity) < 0.5f) velocity = targetV
            angle = (angle + velocity * dt) % 360f
            if (velocity > 0.1f) moving = true
        }

        val armGoal = if (playing) armTarget() else ARM_REST
        val armDelta = armGoal - armAngle
        if (abs(armDelta) > 0.05f) {
            armAngle += armDelta * min(1f, 6f * dt)
            moving = true
        } else armAngle = armGoal

        if (abs(slide - slideTarget) > 0.002f) {
            slide += (slideTarget - slide) * min(1f, 9f * dt)
            moving = true
        } else slide = slideTarget

        if (renderer.step()) moving = true
        invalidate()
        if (moving || playing) {
            postOnAnimation(frameCallback)
        } else {
            running = false
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (playing) kick()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameCallback)
        running = false
        super.onDetachedFromWindow()
    }

    private val cx get() = width / 2f + slide * width * 0.9f
    private val cy get() = height * 0.48f
    private val radius get() = min(width * 0.40f, height * 0.40f)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val p = context.uiPalette()
        val r = radius
        val x = cx
        val y = cy

        // Anillo de espectro alrededor del disco.
        renderer.drawRadial(canvas, x, y, r + density * 6f, min(width, height) * 0.075f)

        // Disco: negro vinilo en ambos modos, con un borde que se integra a la superficie.
        discPaint.color = if (p.isDark) Color.rgb(14, 14, 16) else Color.rgb(24, 24, 26)
        canvas.drawCircle(x, y, r, discPaint)
        groovePaint.strokeWidth = max(1f, density * 0.6f)
        val grooves = 16
        for (i in 0 until grooves) {
            val gr = r * (0.46f + 0.5f * i / grooves)
            groovePaint.color = Color.WHITE.withAlphaF(if (i % 3 == 0) 0.085f else 0.045f)
            canvas.drawCircle(x, y, gr, groovePaint)
        }
        groovePaint.color = p.hairline
        groovePaint.strokeWidth = density
        canvas.drawCircle(x, y, r, groovePaint)

        // Brillo fijo (no gira): dos arcos planos translúcidos como luz de estudio.
        sheenPaint.color = Color.WHITE.withAlphaF(0.07f)
        sheenPaint.strokeWidth = r * 0.34f
        arc.set(x - r * 0.72f, y - r * 0.72f, x + r * 0.72f, y + r * 0.72f)
        canvas.drawArc(arc, 200f, 38f, false, sheenPaint)
        canvas.drawArc(arc, 20f, 38f, false, sheenPaint)

        // Etiqueta con la portada, gira con el disco.
        val lr = r * 0.36f
        canvas.save()
        canvas.rotate(angle, x, y)
        val bmp = cover
        if (bmp != null && shader != null) {
            val scale = (lr * 2f) / min(bmp.width, bmp.height)
            shaderMatrix.reset()
            shaderMatrix.setScale(scale, scale)
            shaderMatrix.postTranslate(x - bmp.width * scale / 2f, y - bmp.height * scale / 2f)
            shader?.setLocalMatrix(shaderMatrix)
            canvas.drawCircle(x, y, lr, labelPaint)
        } else {
            spindlePaint.color = accent
            canvas.drawCircle(x, y, lr, spindlePaint)
        }
        // Marca de giro sutil sobre la etiqueta para que la rotación se lea.
        spindlePaint.color = Color.WHITE.withAlphaF(0.55f)
        canvas.drawCircle(x, y - lr * 0.78f, density * 2.2f, spindlePaint)
        canvas.restore()
        spindlePaint.color = p.surface
        canvas.drawCircle(x, y, density * 5f, spindlePaint)
        groovePaint.color = Color.BLACK.withAlphaF(0.35f)
        canvas.drawCircle(x, y, density * 5f, groovePaint)

        drawTonearm(canvas, x, y, r, p.textSecondary, p.surface)

        if (scratching) drawScratchBubble(canvas, x, y - r - density * 26f, p.surface)
    }

    private fun drawTonearm(canvas: Canvas, x: Float, y: Float, r: Float, tone: Int, surface: Int) {
        val pivotX = x + r * 0.98f
        val pivotY = y - r * 0.98f
        val length = r * 1.42f
        val rad = Math.toRadians((90f + armAngle).toDouble())
        val endX = pivotX + (cos(rad) * length).toFloat()
        val endY = pivotY + (sin(rad) * length).toFloat()
        // Base del brazo.
        armFill.color = tone.blendToward(surface, 0.55f)
        canvas.drawCircle(pivotX, pivotY, density * 16f, armFill)
        armFill.color = tone
        canvas.drawCircle(pivotX, pivotY, density * 7f, armFill)
        // Brazo.
        armPaint.color = tone
        armPaint.strokeWidth = density * 4f
        canvas.drawLine(pivotX, pivotY, endX, endY, armPaint)
        // Cápsula.
        canvas.save()
        canvas.rotate(armAngle + 20f, endX, endY)
        arc.set(endX - density * 7f, endY - density * 4f, endX + density * 7f, endY + density * 14f)
        armFill.color = tone
        canvas.drawRoundRect(arc, density * 3f, density * 3f, armFill)
        armFill.color = accent
        canvas.drawCircle(endX, endY + density * 10f, density * 2f, armFill)
        canvas.restore()
    }

    private fun drawScratchBubble(canvas: Canvas, x: Float, y: Float, surface: Int) {
        val ms = (scratchDegrees / 360f * MS_PER_TURN).toLong()
        val sign = if (ms >= 0) "+" else "−"
        val secs = abs(ms) / 1000
        val text = "$sign${secs / 60}:${(secs % 60).toString().padStart(2, '0')}"
        val w = bubbleText.measureText(text) + density * 24f
        val h = density * 30f
        arc.set(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f)
        bubblePaint.color = accent
        canvas.drawRoundRect(arc, h / 2f, h / 2f, bubblePaint)
        bubbleText.color = if (accent.contrastWhite()) Color.WHITE else Color.BLACK
        canvas.drawText(text, x, y - (bubbleText.descent() + bubbleText.ascent()) / 2f, bubbleText)
    }

    private fun Int.contrastWhite(): Boolean =
        androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE, this or 0xFF000000.toInt()) >= 3.0

    private fun touchAngle(ex: Float, ey: Float): Float =
        Math.toDegrees(atan2((ey - cy).toDouble(), (ex - cx).toDouble())).toFloat()

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                scratching = false
                downX = event.x
                downY = event.y
                lastTouchAngle = touchAngle(event.x, event.y)
                scratchDegrees = 0f
                lastHapticSecond = 0L
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val onDisc = hypot(downX - cx, downY - cy) <= radius
                if (!scratching && scratchEnabled && onDisc && hypot(dx, dy) > touchSlop) {
                    scratching = true
                    velocity = 0f
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                }
                if (!onDisc && abs(dy) > abs(dx) * 1.2f && abs(dy) > touchSlop) {
                    // Gesto vertical fuera del disco: devolverlo al panel (cerrar reproductor).
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
                if (scratching) {
                    val a = touchAngle(event.x, event.y)
                    var d = a - lastTouchAngle
                    if (d > 180f) d -= 360f
                    if (d < -180f) d += 360f
                    lastTouchAngle = a
                    angle = (angle + d) % 360f
                    scratchDegrees += d
                    val second = (scratchDegrees / 360f * MS_PER_TURN / 1000f).toLong()
                    if (second != lastHapticSecond) {
                        lastHapticSecond = second
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                touching = false
                val dx = event.x - downX
                val dy = event.y - downY
                if (scratching) {
                    scratching = false
                    val ms = (scratchDegrees / 360f * MS_PER_TURN).toLong()
                    if (abs(ms) >= 500) callbacks?.onSeekBy(ms)
                } else if (abs(dx) > width * 0.18f && abs(dx) > abs(dy)) {
                    val next = dx < 0
                    callbacks?.onSkip(next)
                    animateTrackChange(next)
                } else if (hypot(dx, dy) < touchSlop) {
                    performClick()
                }
                kick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                touching = false
                scratching = false
                kick()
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

    companion object {
        const val MS_PER_TURN = 8000f
        private const val ARM_REST = -26f
        private const val ARM_START = 5f
        private const val ARM_END = 23f
    }
}
