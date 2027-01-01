package code.name.monkey.retromusic.extensions

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import code.name.monkey.appthemehelper.ThemeStore
import code.name.monkey.retromusic.R
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.R as MaterialR

/**
 * Lenguaje visual del DJ (Lovable-UI-DJ).
 *
 * Reglas del dueño del proyecto: nada de degradados, nada de emojis, nada de neón ni morados.
 * Todo parte del color de acento que el usuario eligió en Retro Music (ThemeStore), mezclado
 * en sólido con la superficie del tema. Así el DJ se ve "de la casa" con cualquier tema
 * (claro, oscuro, negro, Material You) y sólo cambia la intensidad del acento.
 */
object DjPalette {
    /** Acento tal cual lo eligió el usuario en Retro (color propio, pared o Material You). */
    fun accentRaw(context: Context): Int = ThemeStore.accentColor(context)

    /**
     * Acento para gráficos (anillos, arcos, iconos, rellenos): mismo tono que el de Retro,
     * con la luminosidad corregida por modo para tener ≥ 3:1 sobre la superficie.
     * En oscuro/negro un acento muy oscuro se aclara; en claro uno muy pálido se oscurece.
     */
    fun accent(context: Context): Int =
        accentRaw(context).calmed(0.80f, 0.95f).ensureContrast(surface(context), 3.0)

    /** Acento para texto (overlines, enlaces, contadores): ≥ 4.5:1. */
    fun accentText(context: Context): Int =
        accent(context).ensureContrast(surface(context), 4.5)

    fun surface(context: Context): Int =
        context.themeColorAttr(MaterialR.attr.colorSurface, android.R.attr.colorBackground)

    fun onSurface(context: Context): Int =
        context.themeColorAttr(MaterialR.attr.colorOnSurface, android.R.attr.textColorPrimary)

    fun onSurfaceVariant(context: Context): Int =
        context.themeColorAttr(MaterialR.attr.colorOnSurfaceVariant, android.R.attr.textColorSecondary)
            .ensureContrast(surface(context), 4.5)

    /**
     * Superficie sólida teñida con el acento. En modo claro el tinte se reduce (los tintes
     * se notan más sobre blanco) y en negro puro se sube un poco para que las tarjetas
     * se separen del fondo AMOLED.
     */
    fun tint(context: Context, fraction: Float): Int {
        val s = surface(context)
        val k = when {
            ColorUtils.calculateLuminance(s) < 0.005 -> 1.25f
            isDark(context) -> 1f
            else -> 0.7f
        }
        return s.blendToward(accent(context), (fraction * k).coerceIn(0f, 1f))
    }

    /** Trazo sutil para separar tarjetas sin sombra (estilo Apple Music / TIDAL). */
    fun hairline(context: Context): Int =
        ColorUtils.setAlphaComponent(onSurface(context), if (isDark(context)) 0x24 else 0x1C)

    /** Texto legible encima del acento (botón principal relleno). */
    fun onAccent(context: Context): Int = accent(context).djBestOnColor()

    fun isDark(context: Context): Boolean =
        ColorUtils.calculateLuminance(surface(context)) < 0.5
}

/**
 * Tokens de movimiento (M3 "motion physics" convertido a curvas, equivalentes a springs):
 * espacial expresivo para entradas/hero, efectos estándar para color/alpha.
 */
/** Blanco o negro, el que más contraste WCAG dé encima de este color. */
fun Int.djBestOnColor(): Int {
    val c = this or 0xFF000000.toInt()
    return if (ColorUtils.calculateContrast(Color.WHITE, c) >= ColorUtils.calculateContrast(Color.BLACK, c)) {
        Color.WHITE
    } else {
        Color.BLACK
    }
}

object DjMotionTokens {
    /** Espacial expresivo (spring con rebote leve) — 500 ms. */
    val spatial: android.view.animation.Interpolator = PathInterpolator(0.38f, 1.21f, 0.22f, 1.00f)
    /** Espacial rápido (botones, chips, burbujas) — 350 ms. */
    val spatialFast: android.view.animation.Interpolator = PathInterpolator(0.42f, 1.67f, 0.21f, 0.90f)
    /** Efectos (alpha, color) — 200 ms. */
    val effects: android.view.animation.Interpolator = PathInterpolator(0.34f, 0.80f, 0.34f, 1.00f)
    /** Enfatizado desacelerado (entrar a pantalla) — 400 ms. */
    val enter: android.view.animation.Interpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    /** Enfatizado acelerado (salir) — 200 ms. */
    val exit: android.view.animation.Interpolator = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

    const val SPATIAL_MS = 500L
    const val SPATIAL_FAST_MS = 350L
    const val EFFECTS_MS = 200L
    const val ENTER_MS = 400L
    const val EXIT_MS = 200L
}

private val djEase = PathInterpolator(0.2f, 0f, 0f, 1f)

/** Tarjeta hero: color sólido teñido con el acento y trazo fino. Sustituye a applyHeroGradient. */
fun MaterialCardView.applyDjHeroSurface(tint: Float = 0.16f) {
    setCardBackgroundColor(DjPalette.tint(context, tint))
    strokeColor = ColorUtils.setAlphaComponent(DjPalette.accent(context), 0x40)
    strokeWidth = context.dpToPx(1)
    cardElevation = 0f
}

/** Tarjeta secundaria (herramientas, ajustes, voz, secciones): casi superficie, trazo fino. */
fun MaterialCardView.applyDjCardSurface(tint: Float = 0.05f) {
    setCardBackgroundColor(DjPalette.tint(context, tint))
    strokeColor = DjPalette.hairline(context)
    strokeWidth = context.dpToPx(1)
    cardElevation = 0f
}

/** Botón principal: relleno con el acento, texto contrastado. */
fun MaterialButton.applyDjPrimary() {
    val accent = DjPalette.accent(context)
    val on = DjPalette.onAccent(context)
    backgroundTintList = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(ColorUtils.setAlphaComponent(accent, 0x55), accent)
    )
    setTextColor(on)
    iconTint = ColorStateList.valueOf(on)
    rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(on, 0x33))
}

/** Botón tonal: fondo teñido sólido, texto e icono en acento. */
fun MaterialButton.applyDjTonal(tint: Float = 0.14f) {
    val accent = DjPalette.accent(context)
    backgroundTintList = ColorStateList.valueOf(DjPalette.tint(context, tint))
    setTextColor(DjPalette.onSurface(context))
    iconTint = ColorStateList.valueOf(accent)
    rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 0x33))
    strokeWidth = 0
}

/** Botón contorno: trazo fino, icono en acento. */
fun MaterialButton.applyDjOutlined() {
    val accent = DjPalette.accent(context)
    strokeColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 0x66))
    strokeWidth = context.dpToPx(1)
    setTextColor(DjPalette.onSurface(context))
    iconTint = ColorStateList.valueOf(accent)
    rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 0x33))
}

/** Chips tipo "pill" de Apple Music / YouTube Music: seleccionado = acento sólido. */
fun ChipGroup.applyDjChips() {
    val accent = DjPalette.accent(context)
    val on = DjPalette.onAccent(context)
    val idle = DjPalette.tint(context, 0.08f)
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    for (i in 0 until childCount) {
        val chip = getChildAt(i) as? Chip ?: continue
        chip.chipBackgroundColor = ColorStateList(states, intArrayOf(accent, idle))
        chip.setTextColor(ColorStateList(states, intArrayOf(on, DjPalette.onSurface(context))))
        chip.chipStrokeColor = ColorStateList(
            states,
            intArrayOf(accent, DjPalette.hairline(context))
        )
        chip.chipStrokeWidth = context.dpToPx(1).toFloat()
        chip.checkedIconTint = ColorStateList.valueOf(on)
        chip.chipIconTint = ColorStateList(states, intArrayOf(on, accent))
        chip.rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 0x33))
        chip.installPressSpring(0.95f)
        // Pase 2: al elegir un ánimo, tic háptico y un pequeño rebote (spring rápido M3).
        chip.setOnCheckedChangeListener { v, checked ->
            if (!checked || !v.isLaidOut) return@setOnCheckedChangeListener
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            if (!v.context.motionEnabled()) return@setOnCheckedChangeListener
            v.animate().cancel()
            v.scaleX = 0.92f
            v.scaleY = 0.92f
            v.animate().scaleX(1f).scaleY(1f)
                .setDuration(DjMotionTokens.SPATIAL_FAST_MS)
                .setInterpolator(DjMotionTokens.spatialFast)
                .start()
        }
    }
}

/**
 * Esqueleto de carga: bloque sólido teñido que "respira" en opacidad (sin brillo degradado).
 * Devuelve el animador para poder cancelarlo con [djStopSkeleton].
 */
fun View.djSkeletonPulse(): Animator? {
    djStopSkeleton()
    background = context.roundedBg(DjPalette.tint(context, 0.12f), dpToPx(12).toFloat())
    if (!context.motionEnabled()) return null
    val anim = ObjectAnimator.ofFloat(this, View.ALPHA, 0.55f, 1f).apply {
        duration = 900L
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = DjMotionTokens.effects
        start()
    }
    setTag(R.id.dj_ui_tag_skeleton, anim)
    return anim
}

fun View.djStopSkeleton() {
    (getTag(R.id.dj_ui_tag_skeleton) as? Animator)?.cancel()
    setTag(R.id.dj_ui_tag_skeleton, null)
    alpha = 1f
}

/** Entrada de un elemento nuevo con spring M3 (burbujas de chat, tarjetas que aparecen). */
fun View.djSpringIn(delayMs: Long = 0L, fromDp: Float = 14f, fromScale: Float = 0.94f) {
    if (!context.motionEnabled()) {
        alpha = 1f; translationY = 0f; scaleX = 1f; scaleY = 1f
        return
    }
    animate().cancel()
    alpha = 0f
    translationY = dpToPx(fromDp.toInt()).toFloat()
    scaleX = fromScale
    scaleY = fromScale
    animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
        .setStartDelay(delayMs)
        .setDuration(DjMotionTokens.SPATIAL_MS)
        .setInterpolator(DjMotionTokens.spatial)
        .start()
}

/** Cambia un texto con un fundido corto (sin saltos bruscos cuando el DJ re-arma la mezcla). */
fun TextView.djCrossfadeText(newText: CharSequence?) {
    if (text?.toString() == newText?.toString()) return
    if (!context.motionEnabled() || !isLaidOut) {
        text = newText
        return
    }
    animate().cancel()
    animate().alpha(0f).translationY(-dpToPx(4).toFloat()).setDuration(120L)
        .setInterpolator(djEase)
        .withEndAction {
            text = newText
            translationY = dpToPx(4).toFloat()
            animate().alpha(1f).translationY(0f).setDuration(220L).setInterpolator(djEase).start()
        }.start()
}

/**
 * Respiración muy suave (escala 1 → 1.03) para indicar "en vivo" sin distraer.
 * Se detiene sola al salir de la ventana y no corre con animaciones reducidas.
 */
fun View.djBreathe(scale: Float = 1.03f, periodMs: Long = 2400L): Animator? {
    if (!context.motionEnabled()) return null
    (getTag(code.name.monkey.retromusic.R.id.dj_breathe_tag) as? Animator)?.cancel()
    val animator = ObjectAnimator.ofPropertyValuesHolder(
        this,
        PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, scale),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, scale)
    ).apply {
        duration = periodMs / 2
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = DecelerateInterpolator()
    }
    setTag(code.name.monkey.retromusic.R.id.dj_breathe_tag, animator)
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            animator.cancel()
            v.removeOnAttachStateChangeListener(this)
        }
    })
    animator.start()
    return animator
}

fun View.djStopBreathe() {
    (getTag(code.name.monkey.retromusic.R.id.dj_breathe_tag) as? Animator)?.cancel()
    scaleX = 1f
    scaleY = 1f
}

/** Despliega/oculta una sección midiendo su alto real (divulgación progresiva). */
fun View.djSetExpanded(expanded: Boolean, animate: Boolean = true) {
    val target = if (expanded) View.VISIBLE else View.GONE
    if (visibility == target) return
    if (!animate || !context.motionEnabled()) {
        visibility = target
        return
    }
    val parentWidth = (parent as? View)?.width ?: 0
    if (expanded) {
        measure(
            View.MeasureSpec.makeMeasureSpec(parentWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val full = measuredHeight
        layoutParams.height = 1
        visibility = View.VISIBLE
        alpha = 0f
        ValueAnimator.ofInt(1, full).apply {
            duration = 280L
            interpolator = djEase
            addUpdateListener {
                layoutParams.height = it.animatedValue as Int
                requestLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    requestLayout()
                }
            })
            start()
        }
        animate().alpha(1f).setStartDelay(60L).setDuration(240L).start()
    } else {
        val start = height
        ValueAnimator.ofInt(start, 0).apply {
            duration = 220L
            interpolator = djEase
            addUpdateListener {
                layoutParams.height = it.animatedValue as Int
                requestLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    visibility = View.GONE
                    layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    alpha = 1f
                }
            })
            start()
        }
        animate().alpha(0f).setDuration(160L).start()
    }
}

/** Gira un chevron 0 → 180 grados al expandir. */
fun View.djRotateChevron(expanded: Boolean) {
    val target = if (expanded) 180f else 0f
    if (!context.motionEnabled()) {
        rotation = target
        return
    }
    animate().rotation(target).setDuration(240L).setInterpolator(djEase).start()
}

/** Pulso de confirmación (guardado, enviado) sin efectos llamativos. */
fun View.djConfirmPulse() {
    if (!context.motionEnabled()) return
    animate().cancel()
    animate().scaleX(1.06f).scaleY(1.06f).setDuration(110L).setInterpolator(djEase)
        .withEndAction {
            animate().scaleX(1f).scaleY(1f).setDuration(220L).setInterpolator(djEase).start()
        }.start()
}
