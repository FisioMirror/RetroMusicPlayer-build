package code.name.monkey.retromusic.service.djia

/**
 * DJ-A1 — Cálculo puro de crossfade adaptativo basado en marcadores de silencio.
 *
 * Reusa [SilenceDetector.Markers] (introMs, outroMs, internalSilences, confidence) para
 * decidir cuánto debe durar el fade-in y el fade-out al cambiar de pista, sin tocar
 * audio ni Android. Es totalmente puro y testeable en JVM.
 *
 * Reglas de seguridad (default = crossfade fijo actual, sin regresión):
 *  - Opt-in: [PreferenceUtil.djA1AdaptiveCrossfade] (default false).
 *  - Si la confianza es baja o no hay marcadores útiles, se usa [DEFAULT_FADE_MS].
 *  - Las rampas nunca bajan de [MIN_FADE_MS] ni superan [MAX_FADE_MS].
 *  - Nunca se recorta ni modifica el audio (Regla 9): solo se elige la duración de la rampa.
 *
 * Cableado pendiente: usar [plan] en `CrossFadePlayer.crossFade()` cuando el opt-in
 * esté activo; validar en dispositivo midiendo RAM y escuchando el fade.
 */
data class CrossfadePlan(
    val enabled: Boolean,
    val fadeInMs: Long,
    val fadeOutMs: Long,
    val reason: String
)

object DjAdaptiveCrossfade {

    /** Duración por defecto de cada rampa cuando no hay datos suficientes (ms). */
    const val DEFAULT_FADE_MS: Long = 800

    /** Rampa mínima: evita saltos bruscos de volumen. */
    const val MIN_FADE_MS: Long = 300

    /** Rampa máxima: evita desvanecimientos eternos que aburran. */
    const val MAX_FADE_MS: Long = 2000

    /**
     * Umbral de confianza por debajo del cual no se confía en los marcadores y se usa
     * el fade por defecto.
     */
    const val MIN_CONFIDENCE: Float = 0.6f

    /**
     * Si el silencio inicial/final supera este umbral, la rampa correspondiente se
     * acorta porque la pista ya empieza/termina en silencio.
     */
    const val SILENCE_SHORTEN_THRESHOLD_MS: Long = 1500

    /**
     * Calcula el plan de crossfade para un cambio de pista.
     *
     * @param markers marcadores de silencio de la pista entrante (y saliente, si se tiene).
     * @param config  configuración de DJ-A1 (enabled, duraciones por defecto).
     * @return [CrossfadePlan] con fadeInMs/fadeOutMs y un [reason] legible.
     */
    fun plan(
        markers: SilenceDetector.Markers? = null,
        enabled: Boolean = false,
        defaultFadeMs: Long = DEFAULT_FADE_MS
    ): CrossfadePlan {
        if (!enabled) {
            return CrossfadePlan(
                enabled = false,
                fadeInMs = defaultFadeMs.coerceIn(MIN_FADE_MS, MAX_FADE_MS),
                fadeOutMs = defaultFadeMs.coerceIn(MIN_FADE_MS, MAX_FADE_MS),
                reason = "crossfade fijo (DJ-A1 desactivado)"
            )
        }

        val fade = defaultFadeMs.coerceIn(MIN_FADE_MS, MAX_FADE_MS)

        if (markers == null || markers.confidence < MIN_CONFIDENCE) {
            return CrossfadePlan(
                enabled = true,
                fadeInMs = fade,
                fadeOutMs = fade,
                reason = "sin marcadores o confianza baja (${markers?.confidence?.toString() ?: "n/a"}): fade por defecto ${fade} ms"
            )
        }

        // Si la pista empieza con silencio largo, el fade-in puede ser más corto
        // porque el audio ya comienza suave: no hay nada que "suavizar" al inicio.
        val fadeIn = if (markers.introMs >= SILENCE_SHORTEN_THRESHOLD_MS) {
            fade.coerceAtLeast(MIN_FADE_MS).coerceAtMost(fade / 2)
        } else {
            fade
        }

        // Si la pista termina con silencio largo, el fade-out puede ser más corto.
        val fadeOut = if (markers.outroMs >= SILENCE_SHORTEN_THRESHOLD_MS) {
            fade.coerceAtLeast(MIN_FADE_MS).coerceAtMost(fade / 2)
        } else {
            fade
        }

        // Silencios internos frecuentes: pista con muchos pauses; usar fade más corto
        // para no dejar silencio excesivo entre tracks, pero nunca por debajo del mínimo.
        val internalCount = markers.internalSilences.size
        val adjusted = if (internalCount >= 3 && markers.confidence >= MIN_CONFIDENCE) {
            (fade * 0.75).toLong().coerceAtLeast(MIN_FADE_MS)
        } else {
            fade
        }

        val finalFadeIn = fadeIn.coerceAtLeast(MIN_FADE_MS).coerceAtMost(MAX_FADE_MS)
        val finalFadeOut = fadeOut.coerceAtLeast(MIN_FADE_MS).coerceAtMost(MAX_FADE_MS)
        val finalAdjusted = adjusted.coerceAtLeast(MIN_FADE_MS).coerceAtMost(MAX_FADE_MS)

        return CrossfadePlan(
            enabled = true,
            fadeInMs = finalFadeIn,
            fadeOutMs = finalFadeOut,
            reason = "introMs=${markers.introMs}ms outroMs=${markers.outroMs}ms " +
                "internalSilences=${markers.internalSilences.size} confidence=${markers.confidence} " +
                "-> in=${finalFadeIn}ms out=${finalFadeOut}ms (ajustado=${finalAdjusted}ms)"
        )
    }
}
