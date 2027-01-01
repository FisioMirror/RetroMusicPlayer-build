/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.visualizer

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.playerlook.PlayerLookPrefs
import code.name.monkey.retromusic.service.MusicService
import code.name.monkey.retromusic.service.vault.isVaultContent

/**
 * Fuente única de audio para todos los visualizadores del reproductor (overlay sobre la
 * portada, temas Estudio/Vinilo/Casete y la vista previa de ajustes). Mantiene **un solo**
 * [Visualizer] compartido mientras haya oyentes, lo reengancha cuando cambia la sesión de
 * audio (crossfade, cambio de pista) y lo suelta en cuanto nadie mira.
 *
 * Privacidad: con una pista del baúl no captura nada (mismo criterio que los efectos internos).
 * Permiso: `RECORD_AUDIO` es obligatorio para [Visualizer]; sin él queda en [State.NO_PERMISSION].
 */
object PlayerVisualizerEngine {

    enum class State { IDLE, ACTIVE, NO_PERMISSION, PRIVATE, UNAVAILABLE }

    fun interface Listener {
        fun onFrame(frame: VisualizerFrame)
    }

    fun interface StateListener {
        fun onStateChanged(state: State)
    }

    private val main = Handler(Looper.getMainLooper())
    private val listeners = LinkedHashSet<Listener>()
    private val stateListeners = LinkedHashSet<StateListener>()
    private var visualizer: Visualizer? = null
    private var sessionId = -1
    private var appContext: Context? = null
    private var lastWave: ByteArray? = null
    private var receiverRegistered = false
    private var retries = 0

    var state: State = State.IDLE
        private set(value) {
            if (field == value) return
            field = value
            for (l in stateListeners.toList()) l.onStateChanged(value)
        }

    /** Último cuadro emitido (útil para dibujar el primer frame sin esperar). */
    var lastFrame: VisualizerFrame = VisualizerFrame.EMPTY
        private set

    private val playbackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // La sesión puede cambiar con el crossfade o al abrir otra cola: reevaluar.
            main.postDelayed({ refresh() }, 250L)
        }
    }

    private val retryRunnable = Runnable { refresh() }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun register(context: Context, listener: Listener) {
        appContext = context.applicationContext
        listeners.add(listener)
        registerReceiver()
        refresh()
    }

    fun unregister(listener: Listener) {
        listeners.remove(listener)
        if (listeners.isEmpty()) {
            release()
            unregisterReceiver()
            state = State.IDLE
        }
    }

    fun addStateListener(listener: StateListener) {
        stateListeners.add(listener)
        listener.onStateChanged(state)
    }

    fun removeStateListener(listener: StateListener) {
        stateListeners.remove(listener)
    }

    /** Reevalúa permiso, privacidad y sesión; reengancha si hace falta. */
    fun refresh() {
        val context = appContext ?: return
        main.removeCallbacks(retryRunnable)
        if (listeners.isEmpty()) {
            release()
            return
        }
        if (!hasPermission(context)) {
            release()
            state = State.NO_PERMISSION
            return
        }
        val song = MusicPlayerRemote.currentSong
        if (song.isVaultContent(context)) {
            release()
            emit(VisualizerFrame.EMPTY)
            state = State.PRIVATE
            return
        }
        val sid = runCatching { MusicPlayerRemote.audioSessionId }.getOrDefault(-1)
        if (sid <= 0) {
            release()
            state = State.UNAVAILABLE
            // El servicio puede estar conectándose: reintento corto, acotado.
            if (retries++ < 6) main.postDelayed(retryRunnable, 900L)
            return
        }
        retries = 0
        if (visualizer != null && sid == sessionId) {
            state = State.ACTIVE
            return
        }
        start(sid)
    }

    private fun start(sid: Int) {
        release()
        try {
            val v = Visualizer(sid)
            val range = Visualizer.getCaptureSizeRange()
            val size = minOf(1024, range[1]).coerceAtLeast(range[0])
            v.captureSize = size
            val bands = appContext?.let { PlayerLookPrefs.visualizerBands(it) } ?: 32
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(vz: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                        lastWave = waveform?.copyOf()
                    }

                    override fun onFftDataCapture(vz: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        val frame = VisualizerSignal.frame(lastWave, fft, bands)
                        if (Looper.myLooper() == Looper.getMainLooper()) emit(frame)
                        else main.post { emit(frame) }
                    }
                },
                Visualizer.getMaxCaptureRate(),
                true,
                true
            )
            v.enabled = true
            visualizer = v
            sessionId = sid
            state = State.ACTIVE
        } catch (_: Throwable) {
            release()
            state = State.UNAVAILABLE
        }
    }

    private fun emit(frame: VisualizerFrame) {
        lastFrame = frame
        for (l in listeners.toList()) l.onFrame(frame)
    }

    /** Se llama cuando cambia la cantidad de bandas: recrea la captura. */
    fun restart() {
        val sid = sessionId
        release()
        if (sid > 0 && listeners.isNotEmpty()) refresh()
    }

    private fun release() {
        try {
            visualizer?.enabled = false
        } catch (_: Throwable) {
        }
        try {
            visualizer?.release()
        } catch (_: Throwable) {
        }
        visualizer = null
        sessionId = -1
        lastWave = null
    }

    private fun registerReceiver() {
        val context = appContext ?: return
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(MusicService.META_CHANGED)
            addAction(MusicService.PLAY_STATE_CHANGED)
            addAction(MusicService.QUEUE_CHANGED)
        }
        LocalBroadcastManager.getInstance(context).registerReceiver(playbackReceiver, filter)
        receiverRegistered = true
    }

    private fun unregisterReceiver() {
        val context = appContext ?: return
        if (!receiverRegistered) return
        runCatching { LocalBroadcastManager.getInstance(context).unregisterReceiver(playbackReceiver) }
        receiverRegistered = false
        main.removeCallbacks(retryRunnable)
    }
}
