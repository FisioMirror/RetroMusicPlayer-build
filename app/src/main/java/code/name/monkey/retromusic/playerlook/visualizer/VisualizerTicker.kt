/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.visualizer

import android.view.Choreographer

/**
 * Bucle de animación sincronizado con vsync que se detiene solo cuando [onFrame] devuelve
 * `false` (sin señal ni movimiento), así no hay invalidaciones ociosas con la música en pausa.
 */
class VisualizerTicker(private val onFrame: () -> Boolean) : Choreographer.FrameCallback {
    private var running = false

    fun kick() {
        if (running) return
        running = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (onFrame()) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            running = false
        }
    }
}
