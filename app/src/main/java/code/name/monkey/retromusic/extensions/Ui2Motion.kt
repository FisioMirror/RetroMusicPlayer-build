/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.extensions

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.graphics.drawable.ColorDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Sistema de movimiento "Parte 2" basado en resortes físicos, con los tokens de
 * Material 3 Expressive (los mismos que usan Compose y MDC): espaciales para posición/escala
 * y de efectos (sin rebote) para opacidad/color. Sin dependencias nuevas: el resorte se
 * resuelve analíticamente y se usa como interpolador de ValueAnimator / ViewPropertyAnimator.
 *
 * Todo respeta "reducir movimiento" ([motionEnabled]): si está activo, los cambios son
 * instantáneos o un fundido corto.
 */
enum class Ui2Spring(val damping: Float, val stiffness: Float) {
    FAST_SPATIAL(0.6f, 800f),
    DEFAULT_SPATIAL(0.8f, 380f),
    SLOW_SPATIAL(0.8f, 200f),
    STANDARD_FAST_SPATIAL(0.9f, 1400f),
    STANDARD_SPATIAL(0.9f, 700f),
    FAST_EFFECTS(1f, 3800f),
    DEFAULT_EFFECTS(1f, 1600f),
    SLOW_EFFECTS(1f, 800f);

    /** Tiempo hasta que el resorte queda a < 0,2 % de su destino. */
    val durationMs: Long
        get() {
            val w0 = sqrt(stiffness)
            val seconds = -ln(0.002f) / (damping * w0)
            return (seconds * 1000f).toLong().coerceIn(120L, 900L)
        }

    val interpolator: TimeInterpolator get() = SpringInterpolator(damping, stiffness, durationMs)
}

/** Resorte masa-muelle amortiguado (masa 1) normalizado de 0 a 1 en [durationMs]. */
class SpringInterpolator(
    private val damping: Float,
    stiffness: Float,
    private val durationMs: Long
) : TimeInterpolator {
    private val w0 = sqrt(stiffness)
    private val wd = if (damping < 1f) w0 * sqrt(1f - damping * damping) else 0f

    override fun getInterpolation(input: Float): Float {
        if (input >= 1f) return 1f
        val t = input * durationMs / 1000f
        return if (damping < 1f) {
            val env = exp(-damping * w0 * t)
            1f - env * (cos(wd * t) + (damping * w0 / wd) * sin(wd * t))
        } else {
            1f - exp(-w0 * t) * (1f + w0 * t)
        }
    }
}

/** Anima propiedades de la vista con un resorte M3. */
fun View.springAnimate(
    spring: Ui2Spring = Ui2Spring.DEFAULT_SPATIAL,
    startDelay: Long = 0L,
    block: android.view.ViewPropertyAnimator.() -> Unit
) {
    val a = animate().setInterpolator(spring.interpolator)
        .setDuration(if (context.motionEnabled()) spring.durationMs else 0L)
        .setStartDelay(if (context.motionEnabled()) startDelay else 0L)
    a.block()
    a.start()
}

/**
 * Entrada "editorial" de una pantalla (estilo Apple Music / Tidal): los hijos directos del
 * contenedor suben 24 dp y aparecen en cascada con el resorte espacial por defecto.
 */
fun ViewGroup.springCascadeIn(stepMs: Long = 45L, fromDp: Float = 24f, startDelay: Long = 60L) {
    if (!context.motionEnabled()) return
    val dy = fromDp * resources.displayMetrics.density
    var i = 0
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        if (child.visibility != View.VISIBLE) continue
        child.alpha = 0f
        child.translationY = dy
        child.springAnimate(Ui2Spring.DEFAULT_SPATIAL, startDelay + i * stepMs) {
            alpha(1f)
            translationY(0f)
        }
        i++
    }
}

/**
 * Resaltado tonal al presionar (como las filas de Spotify/YouTube Music): un velo del acento
 * al 8–10 % que aparece y se desvanece con resortes de efecto, combinado con la escala suave.
 * Usa `foreground` (API 23+), así no pisa el fondo plano de la fila.
 */
fun View.installPressHighlight(pressedScale: Float = 0.985f) {
    val p = context.uiPalette()
    val veil = ColorDrawable(p.accent.withAlphaF(if (p.isDark) 0.12f else 0.08f)).apply { alpha = 0 }
    if (android.os.Build.VERSION.SDK_INT >= 23) foreground = veil
    var anim: ValueAnimator? = null
    fun fadeTo(target: Int, spring: Ui2Spring) {
        anim?.cancel()
        if (!context.motionEnabled()) { veil.alpha = target; return }
        anim = ValueAnimator.ofInt(veil.alpha, target).apply {
            duration = spring.durationMs
            interpolator = spring.interpolator
            addUpdateListener { veil.alpha = it.animatedValue as Int }
            start()
        }
    }
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fadeTo(255, Ui2Spring.FAST_EFFECTS)
                v.springAnimate(Ui2Spring.STANDARD_FAST_SPATIAL) { scaleX(pressedScale); scaleY(pressedScale) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                fadeTo(0, Ui2Spring.SLOW_EFFECTS)
                v.springAnimate(Ui2Spring.FAST_SPATIAL) { scaleX(1f); scaleY(1f) }
            }
        }
        false
    }
}

/**
 * ItemAnimator con resortes: las filas nuevas suben y aparecen, las eliminadas se encogen y
 * se desvanecen, los cambios hacen un fundido cruzado corto. Se desactiva con movimiento
 * reducido (vuelve al comportamiento instantáneo).
 */
class Ui2SpringItemAnimator : DefaultItemAnimator() {
    init {
        addDuration = Ui2Spring.DEFAULT_SPATIAL.durationMs
        removeDuration = Ui2Spring.DEFAULT_EFFECTS.durationMs
        moveDuration = Ui2Spring.STANDARD_SPATIAL.durationMs
        changeDuration = Ui2Spring.DEFAULT_EFFECTS.durationMs
    }

    override fun animateAdd(holder: RecyclerView.ViewHolder): Boolean {
        val v = holder.itemView
        if (!v.context.motionEnabled()) {
            dispatchAddFinished(holder)
            return false
        }
        v.alpha = 0f
        v.translationY = 18f * v.resources.displayMetrics.density
        v.scaleX = 0.98f
        v.scaleY = 0.98f
        val delay = (holder.bindingAdapterPosition.coerceAtLeast(0).coerceAtMost(10)) * 28L
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setInterpolator(Ui2Spring.DEFAULT_SPATIAL.interpolator)
            .setDuration(addDuration)
            .setStartDelay(delay)
            .withStartAction { dispatchAddStarting(holder) }
            .withEndAction {
                v.alpha = 1f; v.translationY = 0f; v.scaleX = 1f; v.scaleY = 1f
                dispatchAddFinished(holder)
                dispatchFinishedWhenDone()
            }
            .start()
        return false
    }

    override fun animateRemove(holder: RecyclerView.ViewHolder): Boolean {
        val v = holder.itemView
        if (!v.context.motionEnabled()) return super.animateRemove(holder)
        v.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f)
            .setInterpolator(Ui2Spring.DEFAULT_EFFECTS.interpolator)
            .setDuration(removeDuration)
            .setStartDelay(0L)
            .withStartAction { dispatchRemoveStarting(holder) }
            .withEndAction {
                v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f
                dispatchRemoveFinished(holder)
                dispatchFinishedWhenDone()
            }
            .start()
        return false
    }

    override fun endAnimation(item: RecyclerView.ViewHolder) {
        item.itemView.animate().cancel()
        item.itemView.alpha = 1f
        item.itemView.translationY = 0f
        item.itemView.scaleX = 1f
        item.itemView.scaleY = 1f
        super.endAnimation(item)
    }

    private fun dispatchFinishedWhenDone() {
        if (!isRunning) dispatchAnimationsFinished()
    }
}

fun RecyclerView.installUi2ItemAnimator() {
    itemAnimator = Ui2SpringItemAnimator()
}

/**
 * Coreografía de cabecera al desplazar (Apple Music / Spotify): la cabecera hace parallax,
 * se encoge apenas y se desvanece; cuando sale de la vista, el título aparece en la toolbar
 * con un fundido y la toolbar toma un fondo tonal plano con un filete inferior.
 */
class HeroScrollChoreographer(
    private val hero: View,
    private val toolbar: MaterialToolbar,
    private val collapsedTitle: CharSequence
) {
    private val p = hero.context.uiPalette()
    private val reduce = !hero.context.motionEnabled()
    private var titleShown = false
    private val toolbarBg = ColorDrawable(p.surface)
    private var bgAnim: ValueAnimator? = null

    init {
        toolbar.title = collapsedTitle
        toolbar.background = toolbarBg
        titleView()?.alpha = 0f
    }

    fun attach(scroll: NestedScrollView) {
        scroll.setOnScrollChangeListener { _: NestedScrollView, _: Int, y: Int, _: Int, _: Int -> onScrolled(y) }
    }

    fun attach(list: RecyclerView) {
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                onScrolled(recyclerView.computeVerticalScrollOffset())
            }
        })
    }

    private fun titleView(): TextView? {
        for (i in 0 until toolbar.childCount) {
            val c = toolbar.getChildAt(i)
            if (c is TextView && c.text == toolbar.title) return c
        }
        return null
    }

    fun onScrolled(scrollY: Int) {
        val h = (hero.height + hero.top).coerceAtLeast(1)
        val progress = (scrollY.toFloat() / h).coerceIn(0f, 1f)
        if (!reduce) {
            hero.translationY = scrollY * 0.35f
            val s = 1f - 0.04f * progress
            hero.scaleX = s
            hero.scaleY = s
        }
        hero.alpha = 1f - 0.85f * progress
        val show = progress > 0.82f
        if (show != titleShown) {
            titleShown = show
            titleView()?.let { tv ->
                tv.animate().cancel()
                tv.translationY = if (show) 8f * tv.resources.displayMetrics.density else 0f
                tv.springAnimate(Ui2Spring.DEFAULT_SPATIAL) {
                    alpha(if (show) 1f else 0f)
                    translationY(0f)
                }
            }
            animateToolbarBg(if (show) p.tint else p.surface)
            toolbar.elevation = 0f
        }
    }

    private fun animateToolbarBg(target: Int) {
        bgAnim?.cancel()
        val from = toolbarBg.color
        if (reduce) { toolbarBg.color = target; return }
        bgAnim = ValueAnimator.ofArgb(from, target).apply {
            duration = Ui2Spring.SLOW_EFFECTS.durationMs
            interpolator = Ui2Spring.SLOW_EFFECTS.interpolator
            addUpdateListener { toolbarBg.color = it.animatedValue as Int }
            start()
        }
    }
}

/**
 * Paginado con profundidad para listas horizontales con snap (Wrapped): la página activa
 * queda a escala 1; las vecinas se alejan a 0,92, bajan su opacidad y su contenido se desplaza
 * en parallax. Similar al paso entre historias de Spotify Wrapped / Instagram, sin cubo 3D.
 */
fun RecyclerView.installDepthPaging(minScale: Float = 0.92f, minAlpha: Float = 0.55f) {
    if (!context.motionEnabled()) return
    fun apply() {
        val center = width / 2f
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val childCenter = (child.left + child.right) / 2f
            val offset = ((childCenter - center) / width.coerceAtLeast(1)).coerceIn(-1f, 1f)
            val d = abs(offset)
            val scale = 1f - (1f - minScale) * d
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = 1f - (1f - minAlpha) * d
            (child as? ViewGroup)?.getChildAt(0)?.translationX = -offset * child.width * 0.10f
        }
    }
    addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = apply()
    })
    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> apply() }
}

/** Cambia el color de texto con un fundido de color (resorte de efectos). */
fun TextView.animateTextColorTo(target: Int) {
    val from = currentTextColor
    if (from == target) return
    if (!context.motionEnabled()) { setTextColor(target); return }
    ValueAnimator.ofArgb(from, target).apply {
        duration = Ui2Spring.DEFAULT_EFFECTS.durationMs
        interpolator = Ui2Spring.DEFAULT_EFFECTS.interpolator
        addUpdateListener { setTextColor(it.animatedValue as Int) }
        start()
    }
}

