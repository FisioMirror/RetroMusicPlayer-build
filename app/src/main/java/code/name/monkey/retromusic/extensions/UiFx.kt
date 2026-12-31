package code.name.monkey.retromusic.extensions

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ProgressBar
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.util.MotionPreferences
import com.google.android.material.R as MaterialR
import kotlin.math.roundToInt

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

fun Context.gradientBg(
    colors: IntArray,
    radiusPx: Float,
    orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR
): GradientDrawable = GradientDrawable(orientation, colors).apply {
    cornerRadius = radiusPx
}

/** Aplica el gradiente editorial (primaryContainer → secondaryContainer → surface) a una vista. */
fun View.applyHeroGradient(
    cornerDp: Int = 28,
    startAttr: Int = MaterialR.attr.colorPrimaryContainer,
    endAttr: Int = MaterialR.attr.colorSecondaryContainer
) {
    val primary = context.themeColorAttr(startAttr, MaterialR.attr.colorPrimary)
    val secondary = context.themeColorAttr(endAttr, MaterialR.attr.colorPrimary)
    val surface = context.themeColorAttr(MaterialR.attr.colorSurface, MaterialR.attr.colorPrimary)
    val middle = primary.blendToward(secondary, 0.55f)
    val end = primary.blendToward(surface, 0.22f)
    background = context.gradientBg(
        intArrayOf(primary, middle, end),
        context.dpToPx(cornerDp).toFloat()
    )
    clipToOutline = true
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
