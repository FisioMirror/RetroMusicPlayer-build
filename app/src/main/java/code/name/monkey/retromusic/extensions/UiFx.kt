package code.name.monkey.retromusic.extensions

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.view.HapticFeedbackConstants
import android.widget.ImageView
import android.widget.SeekBar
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
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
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
    val isDark: Boolean,
    /** Acento con contraste ≥ 4.5:1 sobre la superficie: úsalo para texto e íconos pequeños. */
    val accentText: Int = accent,
    /** Tema "negro" de Retro (AMOLED): superficies casi negras, rellenos más contenidos. */
    val isBlack: Boolean = false
) {
    /** Escalón tonal i/steps entre la superficie tintada y el acento (para heatmaps y barras). */
    fun step(fraction: Float): Int = tint.blendToward(accent, fraction.coerceIn(0f, 1f))
}

/**
 * Lee SIEMPRE el estado actual de Retro: acento (manual, Material You / MD3, color del fondo
 * de pantalla, desaturado), tema claro/oscuro/negro y superficie. Nada queda cacheado entre
 * pantallas, así que cualquier cambio en Ajustes > Tema se refleja al volver (las Activities
 * basadas en AbsThemeActivity se recrean solas cuando ThemeStore marca un cambio).
 */
fun Context.uiPalette(): UiPalette {
    val raw = runCatching { ThemeStore.accentColor(this) }.getOrDefault(Color.GRAY)
    val surface = themeColorAttr(MaterialR.attr.colorSurface, android.R.attr.colorBackground)
    val dark = surface.luminance() < 0.5f
    val black = surface.luminance() < 0.06f
    val onSurface = themeColorAttr(MaterialR.attr.colorOnSurface, android.R.attr.textColorPrimary)
    val onVariant = themeColorAttr(MaterialR.attr.colorOnSurfaceVariant, android.R.attr.textColorSecondary)
    // Acento calmado (sin neón) y con contraste mínimo 3:1 para rellenos/trazos sobre la superficie.
    val accent = raw.calmed().ensureContrast(surface, 3.0)
    val palette = UiPalette(
        accent = accent,
        accentRaw = raw,
        onAccent = if (ColorUtils.calculateContrast(Color.WHITE, accent.opaque()) >= 4.5) Color.WHITE
        else Color.BLACK,
        surface = surface,
        tint = surface.blendToward(accent, if (black) 0.11f else if (dark) 0.14f else 0.09f),
        tintStrong = surface.blendToward(accent, if (black) 0.20f else if (dark) 0.24f else 0.17f),
        hairline = onSurface.withAlphaF(if (dark) 0.10f else 0.08f),
        textPrimary = onSurface,
        textSecondary = onVariant.ensureContrast(surface, 4.5),
        isDark = dark,
        accentText = accent.ensureContrast(surface, 4.5),
        isBlack = black
    )
    UiTones.update(palette)
    return palette
}

/** Tonos semánticos adaptados al modo actual y armonizados con el acento de Retro. */
fun Context.uiTones(): UiTones.Tones = UiTones.resolve(uiPalette())

private fun Int.opaque(): Int = this or 0xFF000000.toInt()

/** Relación de contraste WCAG entre dos colores (el fondo se toma opaco). */
fun Int.contrastOn(background: Int): Double =
    ColorUtils.calculateContrast(opaque(), background.opaque())

/**
 * Oscurece (sobre fondos claros) o aclara (sobre fondos oscuros) el color en pasos pequeños
 * hasta alcanzar [minRatio]. Conserva el tono: solo mueve la luminosidad.
 */
fun Int.ensureContrast(background: Int, minRatio: Double = 4.5): Int {
    val bg = background.opaque()
    var c = opaque()
    if (ColorUtils.calculateContrast(c, bg) >= minRatio) return this
    val toward = if (bg.luminance() > 0.5f) Color.BLACK else Color.WHITE
    var f = 0f
    while (f < 1f && ColorUtils.calculateContrast(c, bg) < minRatio) {
        f += 0.04f
        c = opaque().blendToward(toward, f)
    }
    return c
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
 * Tarjeta de sección plana: casi la superficie del tema con una pizca del acento y filete de
 * 1 dp. Es la superficie base de los ajustes (ecualizador, dinámica, visualizador, Jam, Drive).
 */
fun View.applySectionCard(cornerDp: Int = 22, tintFraction: Float = 0.05f) {
    val p = context.uiPalette()
    val fraction = if (p.isDark) tintFraction else tintFraction * 0.6f
    applyFlatSurface(p.surface.blendToward(p.accent, fraction), cornerDp, p.hairline)
}

/**
 * Panel interior (pantalla del visualizador, campos, contenedores hundidos): un escalón más
 * profundo que la tarjeta, sin sombra, para dar sensación de "pantalla" o "ranura".
 */
fun View.applyInsetPanel(cornerDp: Int = 16) {
    val p = context.uiPalette()
    val fill = if (p.isDark) p.surface.blendToward(Color.BLACK, 0.30f)
    else p.surface.blendToward(p.textPrimary, 0.045f)
    applyFlatSurface(fill, cornerDp, p.hairline)
}

/**
 * Insignia de ícono: cuadrada redondeada con tinte del acento (íconos de sección) o rellena
 * con el acento y glifo contrastado cuando [filled] es true.
 */
fun ImageView.applyIconBadge(accentFraction: Float = 0.16f, cornerDp: Int = 12, filled: Boolean = false) {
    val p = context.uiPalette()
    if (filled) {
        background = context.roundedBg(p.accent, context.dpToPx(cornerDp).toFloat())
        imageTintList = ColorStateList.valueOf(p.onAccent)
    } else {
        background = context.roundedBg(
            p.accent.withAlphaF(accentFraction),
            context.dpToPx(cornerDp).toFloat()
        )
        imageTintList = ColorStateList.valueOf(p.accent)
    }
}

/** Tiñe un SeekBar con el acento del tema y un riel sobrio (sin colores M3 por defecto). */
fun SeekBar.applyAccentTint(
    accent: Int = context.uiPalette().accent,
    track: Int = context.uiPalette().textSecondary.withAlphaF(0.28f)
) {
    progressTintList = ColorStateList.valueOf(accent)
    thumbTintList = ColorStateList.valueOf(accent)
    progressBackgroundTintList = ColorStateList.valueOf(track)
    splitTrack = false
}

/** Tiñe un interruptor (MaterialSwitch/SwitchCompat) con el acento del tema. */
fun androidx.appcompat.widget.SwitchCompat.applyAccentSwitch(accent: Int = context.uiPalette().accent) {
    val p = context.uiPalette()
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    thumbTintList = ColorStateList(
        states,
        intArrayOf(accent, p.textSecondary.withAlphaF(0.75f))
    )
    trackTintList = ColorStateList(
        states,
        intArrayOf(accent.withAlphaF(0.55f), p.textSecondary.withAlphaF(0.22f))
    )
}

/**
 * Convierte un Spinner plano en un campo tonal redondeado con chevron al final, a juego con
 * los TextInputLayout del resto de la app. El adaptador debe usar item_ui2_spinner_selected
 * y item_ui2_spinner_dropdown para que el texto combine.
 */
fun android.widget.Spinner.applyFieldStyle(cornerDp: Int = 16) {
    val p = context.uiPalette()
    val radius = context.dpToPx(cornerDp).toFloat()
    val shape = context.roundedBg(
        p.tint,
        radius,
        context.dpToPx(1).coerceAtLeast(1),
        p.hairline
    )
    val arrow = androidx.core.content.res.ResourcesCompat
        .getDrawable(context.resources, R.drawable.ic_keyboard_arrow_down, context.theme)
        ?.mutate()
    if (arrow != null) {
        arrow.setTint(p.textSecondary)
        val size = context.dpToPx(22)
        val layers = android.graphics.drawable.LayerDrawable(arrayOf(shape, arrow))
        layers.setLayerGravity(1, android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL)
        layers.setLayerWidth(1, size)
        layers.setLayerHeight(1, size)
        layers.setLayerInsetEnd(1, context.dpToPx(14))
        background = layers
    } else {
        background = shape
    }
    setPadding(0, 0, context.dpToPx(36), 0)
    minimumHeight = context.dpToPx(52)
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
                    v.setTextColor(p.accentText)
                    v.iconTint = android.content.res.ColorStateList.valueOf(p.accent)
                    if (v.strokeColor?.defaultColor == primary) {
                        v.strokeColor = android.content.res.ColorStateList.valueOf(p.accent)
                    }
                }
            }
            is TextView -> if (v.currentTextColor == primary) v.setTextColor(p.accentText)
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
    val p = context.uiPalette()
    val c = color.calmed()
    val fill = p.surface.blendToward(c, if (p.isDark) 0.22f else 0.14f)
    background = context.roundedBg(fill, context.dpToPx(cornerDp).toFloat().coerceAtMost(999f))
    // Texto del chip siempre legible (≥ 4.5:1) en claro, oscuro y negro.
    setTextColor(c.ensureContrast(fill, 4.5))
    val h = context.dpToPx(10)
    val v = context.dpToPx(4)
    setPadding(h, v, h, v)
}

/**
 * Colores semánticos sobrios para estados: ok / aviso / error / info.
 *
 * Ya no son constantes fijas: se recalculan con cada [uiPalette] según el modo (claro, oscuro
 * o negro) y se armonizan con el acento de Retro (MaterialColors.harmonize), de modo que al
 * cambiar el tema o el acento en Ajustes también cambian. Sin naranja ni azul fijos:
 * - OK: verde esmeralda.
 * - WARN: oro/mostaza (amarillo, no naranja).
 * - ERROR: frambuesa.
 * - INFO: el propio acento de Retro.
 */
object UiTones {
    data class Tones(val ok: Int, val warn: Int, val error: Int, val info: Int)

    private val BASE_OK = 0xFF1F9D6E.toInt()
    private val BASE_WARN = 0xFFC7A017.toInt()
    private val BASE_ERROR = 0xFFD0435F.toInt()

    @Volatile
    private var current = Tones(0xFF2E8B63.toInt(), 0xFFA8860F.toInt(), 0xFFC03A55.toInt(), 0xFF607D8B.toInt())

    val OK: Int get() = current.ok
    val WARN: Int get() = current.warn
    val ERROR: Int get() = current.error
    val INFO: Int get() = current.info

    fun resolve(p: UiPalette): Tones {
        fun adapt(base: Int): Int {
            val harmonized = MaterialColors.harmonize(base, p.accentRaw)
            // En oscuro/negro se aclaran para no quedar apagados; en claro se profundizan.
            val moded = when {
                p.isBlack -> harmonized.blendToward(Color.WHITE, 0.30f)
                p.isDark -> harmonized.blendToward(Color.WHITE, 0.22f)
                else -> harmonized.blendToward(Color.BLACK, 0.08f)
            }
            return moded.ensureContrast(p.surface, 3.0)
        }
        return Tones(adapt(BASE_OK), adapt(BASE_WARN), adapt(BASE_ERROR), p.accent)
    }

    internal fun update(p: UiPalette) {
        current = resolve(p)
    }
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

/** Entrada escalonada de los hijos visibles de un contenedor (tarjetas o filas de un scroll). */
fun ViewGroup.staggerChildrenIn(
    stepMs: Long = 55L,
    fromDp: Float = 16f,
    startDelay: Long = 0L,
    skip: Set<View> = emptySet()
) {
    var order = 0
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        if (child.visibility != View.VISIBLE || child in skip) continue
        child.fadeSlideIn(startDelay + order * stepMs, fromDp)
        order++
    }
}

/**
 * Muestra u oculta una vista con un fundido corto y un leve desplazamiento. Pensado para
 * tarjetas de progreso y estados vacíos; con movimiento reducido el cambio es inmediato.
 */
fun View.setVisibleAnimated(visible: Boolean, showDelayMs: Long = 0L) {
    if (visible) {
        if (visibility == View.VISIBLE && alpha > 0.01f) return
        visibility = View.VISIBLE
        fadeSlideIn(showDelayMs, 8f, 240L)
    } else {
        if (visibility != View.VISIBLE) return
        if (!context.motionEnabled()) {
            visibility = View.GONE
            alpha = 1f
            translationY = 0f
            return
        }
        animate().cancel()
        animate().alpha(0f).translationY(dpToPx(6).toFloat()).setDuration(140L)
            .withEndAction {
                visibility = View.GONE
                alpha = 1f
                translationY = 0f
            }.start()
    }
}
