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

/**
 * C3 — Escenas reconocibles para el reconocimiento de entorno sonoro.
 *
 * Mapeadas desde las 521 clases de AudioSet de YAMNet (MediaPipe) o desde el
 * fallback heurístico (SilenceDetector + RMS/bandas de energía).
 */
enum class AudioScene {
    SILENCE,        // silencio ambiente (volumen vuelve a lo normal)
    VOICE,          // voz / conversación (atenuar para no tapar al interlocutor)
    MUSIC,          // música detectada en el entorno (atenuar)
    STREET_NOISE,   // tráfico / ruido de calle (atenuar más)
    INDOOR_LOW,     // interior, bajo ruido (atenuar poco)
    UNKNOWN         // no se pudo clasificar / inicializando (no tocar volumen)
}

/** Resultado de una ventana de análisis de escena. */
data class SceneAnalysis(
    val scene: AudioScene,
    val confidence: Float,      // 0..1, confianza de la clasificación
    val rmsDb: Float,           // dBFS del entorno captado
    val timestampMs: Long
)

/** Mapeo escena -> factor de volumen (1.0 = sin cambio). */
data class VolumeMapping(
    val scene: AudioScene,
    val volumeFactor: Float,    // 0.0..1.0
    val rampMs: Long            // duración del fade para este cambio
)

/** Configuración de C3. */
data class SceneConfig(
    val enabled: Boolean = false,              // opt-in, default OFF
    val sampleRateHz: Int = 16_000,
    val windowMs: Long = 1_000,                // ventana de análisis (ráfaga)
    val intervalMs: Long = 5_000,              // tiempo entre ráfagas (ahorro batería)
    val minConfidence: Float = 0.6f,           // umbral para aceptar una escena nueva
    val debounceMs: Long = 2_000,              // no cambiar si la escena varía antes de esto
    val rampMs: Long = 800,                    // fade suave por defecto
    val volumeMappings: Map<AudioScene, VolumeMapping> = defaultMappings()
)

private fun defaultMappings(): Map<AudioScene, VolumeMapping> = mapOf(
    AudioScene.SILENCE      to VolumeMapping(AudioScene.SILENCE,      1.00f, 800),
    AudioScene.INDOOR_LOW   to VolumeMapping(AudioScene.INDOOR_LOW,   0.90f, 800),
    AudioScene.VOICE        to VolumeMapping(AudioScene.VOICE,        0.70f, 1000),
    AudioScene.MUSIC        to VolumeMapping(AudioScene.MUSIC,        0.60f, 1000),
    AudioScene.STREET_NOISE to VolumeMapping(AudioScene.STREET_NOISE, 0.50f, 1200),
    AudioScene.UNKNOWN      to VolumeMapping(AudioScene.UNKNOWN,      1.00f, 0)
)

/**
 * Política de volumen de C3: pura, determinista y testeable.
 *
 * Reglas de seguridad:
 *  - Nunca baja el volumen por debajo de [MIN_VOLUME_FACTOR] (0.30): el usuario no debe
 *    creer que la app se apagó.
 *  - Si la confianza está por debajo de [minConfidence], se mantiene la escena anterior
 *    (histerese): no se salta entre escenas similares cada ventana.
 *  - [volumeFactorFor] es pura: no toca audio, ni prefs, ni Android.
 */
object SceneVolumePolicy {

    /** Piso mínimo de volumen: nunca se atenúa por debajo de este factor. */
    const val MIN_VOLUME_FACTOR: Float = 0.30f

    /** Factor por defecto cuando C3 está deshabilitado o la escena es UNKNOWN. */
    const val DEFAULT_FACTOR: Float = 1.0f

    /**
     * Devuelve el factor de volumen a aplicar para una escena dada, respetando:
     *  - histerese de confianza (mantener escena previa si confidence < minConfidence),
     *  - piso mínimo [MIN_VOLUME_FACTOR],
     *  - mapeo configurado (o default).
     *
     * @param scene escena detectada ahora
     * @param previousScene escena vigente antes de esta ventana
     * @param confidence confianza de la clasificación actual
     * @param config configuración de C3
     * @return par (factor de volumen, escena efectiva a usar como "anterior" en la próxima llamada)
     */
    fun volumeFactorFor(
        scene: AudioScene,
        previousScene: AudioScene,
        confidence: Float,
        config: SceneConfig
    ): Pair<Float, AudioScene> {
        if (!config.enabled) {
            return Pair(DEFAULT_FACTOR, previousScene)
        }
        val effectiveScene = if (confidence < config.minConfidence) {
            // Histerese: no aceptar la escena nueva si no hay suficiente confianza.
            previousScene
        } else {
            scene
        }

        val mapping = config.volumeMappings[effectiveScene]
            ?: config.volumeMappings[AudioScene.UNKNOWN]
            ?: VolumeMapping(AudioScene.UNKNOWN, DEFAULT_FACTOR, 0)

        // Piso de seguridad: nunca silenciar del todo.
        val factor = mapping.volumeFactor.coerceIn(0f, 1f).coerceAtLeast(MIN_VOLUME_FACTOR)

        return Pair(factor, effectiveScene)
    }

    /** Factor de volumen cuando C3 está deshabilitado. */
    fun factorWhenDisabled(): Float = DEFAULT_FACTOR
}
