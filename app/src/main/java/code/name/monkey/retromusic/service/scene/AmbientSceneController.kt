package code.name.monkey.retromusic.service.scene

import android.content.Context
import code.name.monkey.retromusic.util.PreferenceUtil

/**
 * C3 — Controlador de escena ambiente. Une [AmbientSceneDetector] y
 * [SceneVolumePolicy] y expone el factor de volumen actual para aplicar sobre la
 * reproducción (CrossFadePlayer / AudioManagerPlayback).
 *
 * Default: C3 deshabilitado (opt-in via [PreferenceUtil.sceneAmbientEnabled]).
 * Si está deshabilitado, [currentVolumeFactor] devuelve 1.0f (sin atenuación).
 *
 * Integración pendiente: cablear `currentVolumeFactor()` en `CrossFadePlayer.setVolume`
 * y/o `AudioManagerPlayback` al validar en dispositivo (no verificable headless).
 */
class AmbientSceneController(private val context: Context) {

    private val detector = MediaPipeAmbientSceneDetector(SceneConfig(
        enabled = PreferenceUtil.sceneAmbientEnabled
    ))

    private var previousScene = AudioScene.UNKNOWN
    private var lastFactor = SceneVolumePolicy.DEFAULT_FACTOR
    private var lastUpdateMs = 0L

    /** Inicia la detección (solo si C3 está habilitado en prefs). */
    fun start(listener: SceneListener) {
        if (!PreferenceUtil.sceneAmbientEnabled) return
        detector.start(context, listener)
    }

    /** Detiene la detección. */
    fun stop() {
        detector.stop()
    }

    fun pause() { detector.pause() }
    fun resume() { detector.resume() }

    val isListening: Boolean
        get() = detector.isListening

    /** Devuelve el factor de volumen actual (0.30..1.0). 1.0 = sin atenuación. */
    fun currentVolumeFactor(): Float {
        if (!PreferenceUtil.sceneAmbientEnabled) return SceneVolumePolicy.DEFAULT_FACTOR
        return lastFactor.coerceIn(SceneVolumePolicy.MIN_VOLUME_FACTOR, 1f)
    }

    /** Aplica un nuevo análisis y devuelve (factor, escena efectiva) tras política + debounce. */
    fun applyAnalysis(analysis: SceneAnalysis, config: SceneConfig): Pair<Float, AudioScene> {
        val now = System.currentTimeMillis()
        // Debounce: si la escena cambió muy rápido, mantener la anterior.
        val effectiveScene = if (now - lastUpdateMs < config.debounceMs && analysis.scene != previousScene) {
            previousScene
        } else {
            analysis.scene
        }

        val (factor, nextScene) = SceneVolumePolicy.volumeFactorFor(
            effectiveScene, previousScene, analysis.confidence, config
        )
        previousScene = nextScene
        lastUpdateMs = now
        lastFactor = factor
        return Pair(factor, nextScene)
    }
}
