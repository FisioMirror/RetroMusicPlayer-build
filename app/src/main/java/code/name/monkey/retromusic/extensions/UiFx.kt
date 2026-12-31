package code.name.monkey.retromusic.extensions

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import android.widget.TextView
import code.name.monkey.appthemehelper.ThemeStore
import com.google.android.material.card.MaterialCardView
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ProgressBar
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.util.MotionPreferences
import com.google.android.material.R as MaterialR
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pequeño kit de efectos visuales compartido por las pantallas propias (Wrapped, DJ,
 * etiquetas, importación, actividad e insight). Usa solo tokens Material 3 del tema y
 * respeta la preferencia de movimiento reducido (escala de animaciones del sistema).
 */

fun Context.dpToPx(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

fun View.dpToPx(value: Int): Int = context.dpToPx(value)

fun Context.themeColorAttr(attrRes: Int, fallbackAttr: Int = MaterialR.attr.colorOnSurface): Int {
    val value = TypedValue()
    if (theme.resolveAttribute(attrRes, value, true)) return value.data
    if (theme.resolveAttribute(fallbackAttr, value, true)) return value.data
    return Color.GRAY
}

fun Context.motionEnabled(): Boolean = !MotionPreferences.shouldReduceMotion(this)

fun Int.blendToward(other: Int, fraction: Float): Int {
    val f = fraction.coerceIn(0f, 1f)
    return Color.rgb(
        (Color.red(this) + (Color.red(other) - Color.red(this)) * f).roundToInt(),
        (Color.green(this) + (Color.green(other) - Color.green(this)) * f).roundToInt(),
        (Color.blue(this) + (Color.blue(other) - Color.blue(this)) * f).roundToInt()
    )
}

fun Context.roundedBg(
    color: Int,
    radiusPx: Float,
    strokeWidthPx: Int = 0,
    strokeColor: Int = Color.TRANSPARENT
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = radiusPx
    setColor(color)
    if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
}

/**
 * Regla de diseño del usuario (31-dic): **sin degradados**. Se conserva la firma para no romper
 * llamadas existentes, pero devuelve una superficie plana con el primer color.
 */
@Deprecated("Sin degradados: usar roundedBg/applyHeroSurface", ReplaceWith("roundedBg(colors.first(), radiusPx)"))
fun Context.gradientBg(
    colors: IntArray,
    radiusPx: Float,
    @Suppress("UNUSED_PARAMETER") orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR
): GradientDrawable = roundedBg(colors.firstOrNull() ?: Color.TRANSPARENT, radiusPx)

// ── Paleta tonal derivada del acento Retro ───────────────────────────────────────────────

/**
 * Paleta plana para las pantallas propias. Todo sale del **acento elegido en Retro Music**
 * (ThemeStore) y de la superficie del tema, así no desentona con el resto de la app.
 * [accent] se "calma" (saturación/brillo acotados) para evitar tonos neón en rellenos grandes.
 */
data class UiPalette(
    val accent: Int,
    val accentRaw: Int,
    val onAccent: Int,
    val surface: Int,
    val tint: Int,
    val tintStrong: Int,
    val hairline: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val isDark: Boolean
) {
    /** Escalón tonal i/steps entre la superficie tintada y el acento (para heatmaps y barras). */
    fun step(fraction: Float): Int = tint.blendToward(accent, fraction.coerceIn(0f, 1f))
}

fun Context.uiPalette(): UiPalette {
    val raw = runCatching { ThemeStore.accentColor(this) }.getOrDefault(Color.GRAY)
    val accent = raw.calmed()
    val surface = themeColorAttr(MaterialR.attr.colorSurface, android.R.attr.colorBackground)
    val dark = surface.luminance() < 0.5f
    val onSurface = themeColorAttr(MaterialR.attr.colorOnSurface, android.R.attr.textColorPrimary)
    val onVariant = themeColorAttr(MaterialR.attr.colorOnSurfaceVariant, android.R.attr.textColorSecondary)
    return UiPalette(
        accent = accent,
        accentRaw = raw,
        onAccent = if (accent.luminance() > 0.55f) Color.BLACK else Color.WHITE,
        surface = surface,
        tint = surface.blendToward(accent, if (dark) 0.14f else 0.09f),
        tintStrong = surface.blendToward(accent, if (dark) 0.24f else 0.17f),
        hairline = onSurface.withAlphaF(if (dark) 0.10f else 0.08f),
        textPrimary = onSurface,
        textSecondary = onVariant,
        isDark = dark
    )
}

fun Int.withAlphaF(alpha: Float): Int =
    Color.argb((alpha.coerceIn(0f, 1f) * 255f).roundToInt(), Color.red(this), Color.green(this), Color.blue(this))

fun Int.luminance(): Float =
    (0.2126f * Color.red(this) + 0.7152f * Color.green(this) + 0.0722f * Color.blue(this)) / 255f

/** Acota saturación y brillo para que un acento muy vivo no se vea neón en superficies grandes. */
fun Int.calmed(maxSaturation: Float = 0.72f, maxValue: Float = 0.90f): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(this, hsv)
    hsv[1] = hsv[1].coerceAtMost(maxSaturation)
    hsv[2] = hsv[2].coerceAtMost(maxValue)
    return Color.HSVToColor(Color.alpha(this), hsv)
}

/**
 * Superficie hero plana: tinte tonal del acento + filete de 1 dp. Reemplaza al antiguo
 * gradiente editorial (regla: sin degradados).
 */
fun View.applyHeroSurface(cornerDp: Int = 28, strong: Boolean = false) {
    val p = context.uiPalette()
    val fill = if (strong) p.tintStrong else p.tint
    val stroke = p.accent.withAlphaF(if (p.isDark) 0.22f else 0.16f)
    applyFlatSurface(fill, cornerDp, stroke)
}

/**
 * Aplica un fondo plano redondeado. Con MaterialCardView usa su API (no admite background
 * propio); con cualquier otra vista usa un GradientDrawable de un solo color.
 */
fun View.applyFlatSurface(fill: Int, cornerDp: Int, strokeColor: Int = Color.TRANSPARENT) {
    val radius = context.dpToPx(cornerDp).toFloat()
    val strokeW = if (Color.alpha(strokeColor) == 0) 0 else context.dpToPx(1).coerceAtLeast(1)
    if (this is MaterialCardView) {
        setCardBackgroundColor(fill)
        this.radius = radius
        this.strokeWidth = strokeW
        this.strokeColor = strokeColor
        cardElevation = 0f
    } else {
        background = context.roundedBg(fill, radius, strokeW, strokeColor)
        clipToOutline = true
    }
}

/** Compatibilidad: las pantallas que pedían el gradiente ahora reciben la superficie plana. */
fun View.applyHeroGradient(
    cornerDp: Int = 28,
    @Suppress("UNUSED_PARAMETER") startAttr: Int = MaterialR.attr.colorPrimaryContainer,
    @Suppress("UNUSED_PARAMETER") endAttr: Int = MaterialR.attr.colorSecondaryContainer
) = applyHeroSurface(cornerDp)

/** Tarjeta secundaria plana (tiles, filas destacadas). */
fun View.applyTileSurface(cornerDp: Int = 18) {
    val p = context.uiPalette()
    applyFlatSurface(p.surface.blendToward(p.textPrimary, if (p.isDark) 0.06f else 0.035f), cornerDp, p.hairline)
}

/**
 * Recorre la jerarquía y reemplaza el `colorPrimary` del tema Material (que en Retro puede ser
 * el violeta base de M3) por el acento elegido en Retro Music: textos, íconos, botones e
 * indicadores de progreso. Así los layouts existentes armonizan sin reescribirlos.
 */
fun View.retintPrimaryToAccent() {
    val primary = context.themeColorAttr(MaterialR.attr.colorPrimary, MaterialR.attr.colorOnSurface)
    val p = context.uiPalette()
    fun walk(v: View) {
        when (v) {
            is com.google.android.material.button.MaterialButton -> {
                val bg = v.backgroundTintList?.defaultColor
                if (bg == primary) {
                    v.backgroundTintList = android.content.res.ColorStateList.valueOf(p.accent)
                    v.setTextColor(p.onAccent)
                    v.iconTint = android.content.res.ColorStateList.valueOf(p.onAccent)
                } else if (v.currentTextColor == primary) {
                    v.setTextColor(p.accent)
                    v.iconTint = android.content.res.ColorStateList.valueOf(p.accent)
                    if (v.strokeColor?.defaultColor == primary) {
                        v.strokeColor = android.content.res.ColorStateList.valueOf(p.accent)
                    }
                }
            }
            is TextView -> if (v.currentTextColor == primary) v.setTextColor(p.accent)
            is android.widget.ImageView -> if (v.imageTintList?.defaultColor == primary) {
                v.imageTintList = android.content.res.ColorStateList.valueOf(p.accent)
            }
            is com.google.android.material.progressindicator.BaseProgressIndicator<*> -> v.setIndicatorColor(p.accent)
        }
        if (v is android.widget.CompoundButton && v.buttonTintList?.defaultColor == primary) {
            v.buttonTintList = android.content.res.ColorStateList.valueOf(p.accent)
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }
    walk(this)
}

/** Chip de estado plano: fondo del color al 14 % y texto del color pleno. */
fun TextView.applyStatusChip(color: Int, cornerDp: Int = 999) {
    val c = color.calmed()
    background = context.roundedBg(c.withAlphaF(0.14f), context.dpToPx(cornerDp).toFloat().coerceAtMost(999f))
    setTextColor(c)
    val h = context.dpToPx(10)
    val v = context.dpToPx(4)
    setPadding(h, v, h, v)
}

/** Colores semánticos sobrios (sin neón) para estados: ok / aviso / error / neutro. */
object UiTones {
    const val OK = 0xFF3E9B6A.toInt()
    const val WARN = 0xFFC98A2B.toInt()
    const val ERROR = 0xFFC2554D.toInt()
    const val INFO = 0xFF4F86B8.toInt()
}

// ── Motion ──────────────────────────────────────────────────────────────────────────────

/** Contador animado (tipo Replay de Apple Music): de 0 a [target] con desaceleración. */
fun TextView.countUp(
    target: Long,
    duration: Long = 900L,
    delayMs: Long = 0L,
    format: (Long) -> String = { java.text.NumberFormat.getIntegerInstance().format(it) }
) {
    (getTag(R.id.ui2_count_tag) as? ValueAnimator)?.cancel()
    if (!context.motionEnabled() || target <= 0L) {
        text = format(target)
        return
    }
    text = format(0L)
    val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        this.duration = duration
        startDelay = delayMs
        interpolator = DecelerateInterpolator(2.2f)
        addUpdateListener { text = format((target * (it.animatedValue as Float)).roundToLong()) }
    }
    setTag(R.id.ui2_count_tag, anim)
    anim.start()
}

/** Respiración suave infinita (indicadores "en vivo"). Se detiene con [stopBreathing]. */
fun View.breathe(minAlpha: Float = 0.45f, period: Long = 1600L) {
    stopBreathing()
    if (!context.motionEnabled()) return
    val anim = ObjectAnimator.ofFloat(this, View.ALPHA, 1f, minAlpha).apply {
        duration = period / 2
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = DecelerateInterpolator()
    }
    setTag(R.id.ui2_breath_tag, anim)
    anim.start()
}

fun View.stopBreathing() {
    (getTag(R.id.ui2_breath_tag) as? ValueAnimator)?.cancel()
    setTag(R.id.ui2_breath_tag, null)
    alpha = 1f
}

/** Flotación lenta vertical (portadas destacadas). */
fun View.floatGently(amplitudeDp: Float = 4f, period: Long = 3600L) {
    (getTag(R.id.ui2_float_tag) as? ValueAnimator)?.cancel()
    if (!context.motionEnabled()) return
    val amp = amplitudeDp * resources.displayMetrics.density
    val anim = ObjectAnimator.ofFloat(this, View.TRANSLATION_Y, -amp, amp).apply {
        duration = period / 2
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = android.view.animation.AccelerateDecelerateInterpolator()
    }
    setTag(R.id.ui2_float_tag, anim)
    anim.start()
}

fun View.stopFloating() {
    (getTag(R.id.ui2_float_tag) as? ValueAnimator)?.cancel()
    translationY = 0f
}

/** Sacudida corta horizontal para errores de validación. */
fun View.shakeNo() {
    if (!context.motionEnabled()) return
    val d = 8f * resources.displayMetrics.density
    ObjectAnimator.ofFloat(this, View.TRANSLATION_X, 0f, -d, d, -d * 0.6f, d * 0.6f, 0f).apply {
        duration = 360L
        start()
    }
}

/** Háptica ligera (tick) y de confirmación. Respeta la configuración del sistema. */
fun View.hapticTick() {
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

fun View.hapticConfirm() {
    val c = if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
    else HapticFeedbackConstants.VIRTUAL_KEY
    performHapticFeedback(c)
}

/** Fundido cruzado de texto (cambios de estado sin salto brusco). */
fun TextView.crossfadeText(newText: CharSequence, duration: Long = 180L) {
    if (text == newText) return
    if (!context.motionEnabled()) {
        text = newText
        return
    }
    animate().cancel()
    animate().alpha(0f).setDuration(duration / 2).withEndAction {
        text = newText
        animate().alpha(1f).setDuration(duration / 2).start()
    }.start()
}

fun View.fadeSlideIn(delayMs: Long = 0L, fromDp: Float = 16f, duration: Long = 360L) {
    animate().cancel()
    if (!context.motionEnabled()) {
        alpha = 1f
        translationY = 0f
        return
    }
    alpha = 0f
    translationY = fromDp * resources.displayMetrics.density
    animate()
        .alpha(1f)
        .translationY(0f)
        .setStartDelay(delayMs)
        .setDuration(duration)
        .setInterpolator(DecelerateInterpolator(1.8f))
        .start()
}

fun View.popIn(delayMs: Long = 0L, duration: Long = 320L) {
    animate().cancel()
    if (!context.motionEnabled()) {
        alpha = 1f
        scaleX = 1f
        scaleY = 1f
        return
    }
    alpha = 0f
    scaleX = 0.88f
    scaleY = 0.88f
    animate()
        .alpha(1f)
        .scaleX(1f)
        .scaleY(1f)
        .setStartDelay(delayMs)
        .setDuration(duration)
        .setInterpolator(OvershootInterpolator(1.4f))
        .start()
}

fun View.pulseOnce(scale: Float = 1.08f, duration: Long = 220L) {
    if (!context.motionEnabled()) return
    animate().cancel()
    alpha = 1f
    translationY = 0f
    scaleX = 1f
    scaleY = 1f
    animate()
        .scaleX(scale)
        .scaleY(scale)
        .setDuration(duration / 2)
        .setInterpolator(DecelerateInterpolator())
        .withEndAction {
            animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(duration / 2)
                .setInterpolator(OvershootInterpolator(1.8f))
                .start()
        }
        .start()
}

/**
 * Feedback táctil tipo Apple Music / TIDAL: el botón se comprime levemente al tocarlo y
 * vuelve con un pequeño rebote al soltar. Devuelve false para no consumir el click.
 */
fun View.installPressSpring(pressedScale: Float = 0.94f) {
    if (getTag(R.id.press_spring_tag) == true) return
    setTag(R.id.press_spring_tag, true)
    setOnTouchListener(object : View.OnTouchListener {
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            if (v.isEnabled && v.context.motionEnabled()) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN ->
                        v.animate()
                            .scaleX(pressedScale)
                            .scaleY(pressedScale)
                            .setDuration(110)
                            .setInterpolator(DecelerateInterpolator())
                            .start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(220)
                            .setInterpolator(OvershootInterpolator(2f))
                            .start()
                }
            }
            return false
        }
    })
}

fun ProgressBar.animateProgressTo(target: Int, duration: Long = 450L) {
    if (!context.motionEnabled()) {
        progress = target
        return
    }
    ObjectAnimator.ofInt(this, "progress", progress, target).apply {
        setDuration(duration)
        interpolator = DecelerateInterpolator()
        start()
    }
}

fun List<View>.staggerIn(stepMs: Long = 55L, fromDp: Float = 18f, startDelay: Long = 0L) {
    forEachIndexed { index, view ->
        if (view.visibility == View.VISIBLE) {
            view.fadeSlideIn(startDelay + index * stepMs, fromDp)
        }
    }
}
