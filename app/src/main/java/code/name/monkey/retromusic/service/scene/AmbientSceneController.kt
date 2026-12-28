/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.scene

import android.content.Context
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * C3 — Controlador de escena de sonido ambiente.
 *
 * Coordina:
 *  1. [AmbientSceneDetector] — captura ráfagas de micrófono y clasifica la escena.
 *  2. [SceneVolumePolicy] — convierte la escena en un factor de volumen (0.30..1.0).
 *  3. [CrossFadePlayer.ambientVolumeFactor] / [RetroExoPlayer.ambientVolumeFactor] — aplica el factor.
 *
 * Todo es opt-in: [PreferenceUtil.sceneAmbientEnabled] default OFF.
 * Nunca escucha continuamente: ráfagas de [SceneConfig.windowMs] cada [SceneConfig.intervalMs].
 * Pausa automática cuando la app pasa a fondo.
 */
class AmbientSceneController(
    private val context: Context,
    private val detector: AmbientSceneDetector,
    private val policy: SceneVolumePolicy = SceneVolumePolicy
) : AmbientSceneDetector.SceneListener {

    private val config: SceneConfig = SceneConfig(
        enabled = PreferenceUtil.sceneAmbientEnabled
    )

    private val scope = CoroutineScope(Job() + Dispatchers.Default)

    private var previousScene: AudioScene = AudioScene.UNKNOWN
    private var currentFactor: Float = policy.factorWhenDisabled()
    private var attached = false

    /** Último factor aplicado (para lectura externa sin bloquear). */
    val currentVolumeFactor: Float
        get() = currentFactor

    /** Si el controlador está activo (escena habilitada y escuchando). */
    val isActive: Boolean
        get() = attached && detector.isEnabled && detector.isListening

    override fun onSceneChanged(analysis: SceneAnalysis) {
        try {
            val (factor, effectiveScene) = policy.volumeFactorFor(
                scene = analysis.scene,
                previousScene = previousScene,
                confidence = analysis.confidence,
                config = config
            )
            previousScene = effectiveScene
            currentFactor = factor

            // Notificar a los suscriptores (MusicService aplica el factor al reproductor).
            onFactorChanged?.invoke(factor)
        } catch (_: Throwable) {
            // Nunca tirar excepciones desde el controlador de escena.
            currentFactor = policy.factorWhenDisabled()
            onFactorChanged?.invoke(currentFactor)
        }
    }

    /** Callback para notificar cambios de factor de volumen a quien se haya attachado. */
    var onFactorChanged: ((Float) -> Unit)? = null

    /** Arranca el detector y empieza a emitir factores de volumen. */
    fun start() {
        if (attached) return
        if (!config.enabled) {
            currentFactor = policy.factorWhenDisabled()
            onFactorChanged?.invoke(currentFactor)
            attached = true
            return
        }
        try {
            detector.start(context.applicationContext, this)
            attached = true
        } catch (_: Throwable) {
            // Si falla el detector (permiso, hardware, MediaPipe), mantener factor por defecto.
            currentFactor = policy.factorWhenDisabled()
            onFactorChanged?.invoke(currentFactor)
            attached = true
        }
    }

    /** Detiene el detector y restaura el volumen por defecto. */
    fun stop() {
        if (!attached) return
        try {
            detector.stop()
        } catch (_: Throwable) {
            // Ignorar errores al detener.
        }
        attached = false
        currentFactor = policy.factorWhenDisabled()
        onFactorChanged?.invoke(currentFactor)
        previousScene = AudioScene.UNKNOWN
    }

    /** Pausa el análisis (app en fondo). */
    fun pause() {
        try {
            detector.pause()
        } catch (_: Throwable) {
            // Ignorar.
        }
    }

    /** Reanuda el análisis (app en primer plano). */
    fun resume() {
        try {
            detector.resume()
        } catch (_: Throwable) {
            // Ignorar.
        }
    }

    companion object {
        @Volatile
        private var instance: AmbientSceneController? = null

        /**
         * Obtiene (o crea) el controlador singleton para [context].
         * Usar [attach] desde MusicService.onCreate para integrar con el reproductor.
         */
        fun get(context: Context): AmbientSceneController {
            return instance ?: synchronized(this) {
                instance ?: AmbientSceneController(
                    context = context.applicationContext,
                    detector = MediaPipeAmbientSceneDetector(SceneConfig(
                        enabled = PreferenceUtil.sceneAmbientEnabled
                    ))
                ).also { instance = it }
            }
        }
    }
}

/**
 * C3 — Punto de integración con MusicService.
 *
 * MusicService.onCreate llama a [attach] para que el factor de escena ambiente
 * se aplique al reproductor activo (CrossFadePlayer o RetroExoPlayer).
 */
object AmbientSceneRuntime {

    private var controller: AmbientSceneController? = null

    /**
     * Conecta el controlador de escena ambiente con el reproductor de [context].
     * Cada vez que cambia la escena, se invoca [onFactorChanged] con el nuevo factor.
     */
    fun attach(context: Context, onFactorChanged: (Float) -> Unit) {
        controller = AmbientSceneController.get(context)
        controller?.onFactorChanged = onFactorChanged
        controller?.start()
    }

    /** Desconecta y detiene el controlador. Llamar desde MusicService.onDestroy si es necesario. */
    fun detach() {
        controller?.stop()
        controller = null
    }

    /** El factor de volumen actual (1.0f si C3 está deshabilitado). */
    val currentFactor: Float
        get() = controller?.currentVolumeFactor ?: SceneVolumePolicy.factorWhenDisabled()
}
