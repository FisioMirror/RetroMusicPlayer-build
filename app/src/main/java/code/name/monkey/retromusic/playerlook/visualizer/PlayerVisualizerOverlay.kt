/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.visualizer

import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.fragments.base.AbsPlayerFragment
import code.name.monkey.retromusic.playerlook.PlayerLookPrefs
import code.name.monkey.retromusic.playerlook.VisualizerColorSource
import code.name.monkey.retromusic.playerlook.VisualizerPlacement
import com.google.android.material.bottomsheet.BottomSheetBehavior

/** Los temas que ya dibujan su propio visualizador implementan esta marca para no duplicarlo. */
interface PlayerLookIntegratedVisualizer

/**
 * Visualizador superpuesto sobre la portada de **cualquier** tema del reproductor de Retro Music
 * (Normal, Flat, MD3, Card…), sin tocar sus layouts: dibuja en el `overlay` del contenedor
 * `playerAlbumCoverFragment`. Se activa desde Ajustes > Personalizar > Estudio de apariencia.
 * Sólo anima con el panel del reproductor expandido.
 */
class PlayerVisualizerOverlay private constructor(
    private val fragment: AbsPlayerFragment,
    private val host: View
) : Drawable(), PlayerVisualizerEngine.Listener,
    SharedPreferences.OnSharedPreferenceChangeListener, DefaultLifecycleObserver {

    private val context = host.context
    private val density = context.resources.displayMetrics.density
    private val renderer = VisualizerRenderer(density)
    private var attachedToOverlay = false
    private var registered = false
    private var started = false
    private var coverColor: Int? = null
    private val ticker = VisualizerTicker {
        val moving = renderer.step()
        invalidateSelf()
        moving && panelExpanded()
    }
    private val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBounds() }

    private fun panelExpanded(): Boolean = runCatching {
        fragment.mainActivity.getBottomSheetBehavior().state == BottomSheetBehavior.STATE_EXPANDED
    }.getOrDefault(true)

    private fun applyPrefs() {
        renderer.style = PlayerLookPrefs.visualizerStyle(context)
        renderer.intensity = PlayerLookPrefs.visualizerIntensity(context) / 100f
        val full = PlayerLookPrefs.visualizerPlacement(context) == VisualizerPlacement.COVER_FULL
        renderer.opacity = if (full) 0.55f else 0.92f
        val palette = context.uiPalette()
        renderer.color = when (PlayerLookPrefs.visualizerColor(context)) {
            VisualizerColorSource.ACCENT -> palette.accent
            VisualizerColorSource.COVER -> coverColor ?: palette.accent
            VisualizerColorSource.MONO -> android.graphics.Color.WHITE
        }
        updateBounds()
    }

    private fun updateBounds() {
        val w = host.width
        val h = host.height
        if (w <= 0 || h <= 0) return
        val inset = (20 * density).toInt()
        val full = PlayerLookPrefs.visualizerPlacement(context) == VisualizerPlacement.COVER_FULL
        if (full) setBounds(inset, inset, w - inset, h - inset)
        else setBounds(inset, (h * 0.70f).toInt(), w - inset, h - (14 * density).toInt())
        invalidateSelf()
    }

    private fun sync() {
        val enabled = started && PlayerLookPrefs.visualizerEnabled(context)
        if (enabled && !attachedToOverlay) {
            host.overlay.add(this)
            host.addOnLayoutChangeListener(layoutListener)
            attachedToOverlay = true
            applyPrefs()
        } else if (!enabled && attachedToOverlay) {
            host.overlay.remove(this)
            host.removeOnLayoutChangeListener(layoutListener)
            attachedToOverlay = false
        }
        if (enabled && !registered) {
            PlayerVisualizerEngine.register(context, this)
            registered = true
        } else if (!enabled && registered) {
            PlayerVisualizerEngine.unregister(this)
            registered = false
            ticker.stop()
        }
    }

    override fun onFrame(frame: VisualizerFrame) {
        renderer.submit(frame)
        if (!panelExpanded()) return
        if (context.motionEnabled()) ticker.kick() else {
            renderer.snap()
            invalidateSelf()
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        started = true
        PlayerLookPrefs.prefs(context).registerOnSharedPreferenceChangeListener(this)
        sync()
    }

    override fun onStop(owner: LifecycleOwner) {
        started = false
        PlayerLookPrefs.prefs(context).unregisterOnSharedPreferenceChangeListener(this)
        sync()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        started = false
        sync()
        owner.lifecycle.removeObserver(this)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == null || key !in PlayerLookPrefs.VISUALIZER_KEYS) return
        if (key == PlayerLookPrefs.KEY_VISUALIZER_BANDS) PlayerVisualizerEngine.restart()
        sync()
        if (attachedToOverlay) applyPrefs()
    }

    fun onCoverColor(color: Int) {
        coverColor = color
        if (attachedToOverlay) applyPrefs()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        renderer.draw(canvas, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
    }

    override fun setAlpha(alpha: Int) {
        renderer.opacity = alpha / 255f
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /**
         * Engancha el overlay a la portada del tema, atado al ciclo de vida de la vista.
         * No hace nada si el tema integra su propio visualizador o no tiene portada estándar.
         */
        fun attach(fragment: AbsPlayerFragment, root: View) {
            if (fragment is PlayerLookIntegratedVisualizer) return
            val host = root.findViewById<View>(R.id.playerAlbumCoverFragment) ?: return
            val overlay = PlayerVisualizerOverlay(fragment, host)
            fragment.viewLifecycleOwner.lifecycle.addObserver(overlay)
            fragment.libraryViewModel.paletteColor.observe(fragment.viewLifecycleOwner) { color ->
                overlay.onCoverColor(color)
            }
        }
    }
}
