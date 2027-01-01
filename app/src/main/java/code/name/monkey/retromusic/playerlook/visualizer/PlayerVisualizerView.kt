/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.visualizer

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.playerlook.PlayerLookPrefs
import code.name.monkey.retromusic.playerlook.VisualizerColorSource
import code.name.monkey.retromusic.playerlook.VisualizerLookStyle

/**
 * Visualizador en una vista propia (franja del tema Estudio, vista previa de ajustes).
 * Se engancha a [PlayerVisualizerEngine] sólo mientras está adjunto, visible y habilitado.
 *
 * [forceEnabled] ignora el interruptor global (vista previa del Estudio de apariencia).
 * [styleOverride] fija el estilo (p. ej. tarjetas de selección de estilo).
 */
class PlayerVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr),
    PlayerVisualizerEngine.Listener,
    SharedPreferences.OnSharedPreferenceChangeListener {

    private val renderer = VisualizerRenderer(resources.displayMetrics.density)
    private val ticker = VisualizerTicker {
        val moving = renderer.step()
        invalidate()
        moving
    }
    private var registered = false

    var forceEnabled: Boolean = false
        set(value) {
            field = value
            syncRegistration()
        }

    var styleOverride: VisualizerLookStyle? = null
        set(value) {
            field = value
            applyPrefs()
        }

    /** Color de la portada (lo pasa el tema cuando la fuente de color es «Portada»). */
    var coverColor: Int? = null
        set(value) {
            field = value
            applyPrefs()
        }

    /** Color fijo que pisa la preferencia. */
    var colorOverride: Int? = null
        set(value) {
            field = value
            applyPrefs()
        }

    var opacity: Float
        get() = renderer.opacity
        set(value) {
            renderer.opacity = value
            invalidate()
        }

    /** Nivel suavizado actual (0..1), útil para animaciones acopladas. */
    val level: Float get() = renderer.level
    val bass: Float get() = renderer.bass

    init {
        applyPrefs()
        if (isInEditMode) renderer.submit(VisualizerFrame(FloatArray(24) { (it % 7) / 7f }, FloatArray(0), 0.3f, 0.4f))
    }

    private fun applyPrefs() {
        renderer.style = styleOverride ?: PlayerLookPrefs.visualizerStyle(context)
        renderer.intensity = PlayerLookPrefs.visualizerIntensity(context) / 100f
        val palette = context.uiPalette()
        renderer.color = colorOverride ?: when (PlayerLookPrefs.visualizerColor(context)) {
            VisualizerColorSource.ACCENT -> palette.accent
            VisualizerColorSource.COVER -> coverColor ?: palette.accent
            VisualizerColorSource.MONO -> palette.textPrimary
        }
        invalidate()
    }

    private fun shouldRun(): Boolean =
        isAttachedToWindow && windowVisibility == VISIBLE &&
            (forceEnabled || PlayerLookPrefs.visualizerEnabled(context))

    private fun syncRegistration() {
        val run = shouldRun()
        if (run && !registered) {
            PlayerVisualizerEngine.register(context, this)
            registered = true
        } else if (!run && registered) {
            PlayerVisualizerEngine.unregister(this)
            registered = false
            ticker.stop()
        }
    }

    override fun onFrame(frame: VisualizerFrame) {
        renderer.submit(frame)
        if (context.motionEnabled()) ticker.kick() else {
            renderer.snap()
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        PlayerLookPrefs.prefs(context).registerOnSharedPreferenceChangeListener(this)
        applyPrefs()
        syncRegistration()
    }

    override fun onDetachedFromWindow() {
        PlayerLookPrefs.prefs(context).unregisterOnSharedPreferenceChangeListener(this)
        if (registered) {
            PlayerVisualizerEngine.unregister(this)
            registered = false
        }
        ticker.stop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncRegistration()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == null || key !in PlayerLookPrefs.VISUALIZER_KEYS) return
        applyPrefs()
        if (key == PlayerLookPrefs.KEY_VISUALIZER_BANDS) PlayerVisualizerEngine.restart()
        syncRegistration()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.draw(
            canvas,
            paddingLeft.toFloat(),
            paddingTop.toFloat(),
            (width - paddingRight).toFloat(),
            (height - paddingBottom).toFloat()
        )
    }
}
