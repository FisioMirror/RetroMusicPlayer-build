/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.db.PlayEventEntity

/**
 * N8 — política pura de aprendizaje local a partir de la reproducción real.
 *
 * - Un salto temprano (antes de la mitad de la pista) baja el peso del artista.
 * - Completar una pista lo sube.
 * - Repetir la misma pista (volver a empezarla después de cerrar la anterior) suma un bonus.
 *
 * Los deltas son deliberadamente chicos y se acumulan dentro de [-1, 1] vía
 * [LearnedTasteWeights]. Nunca aprende de eventos del baúl (privacidad) ni requiere red.
 */
object LearnedTastePolicy {
    const val SKIP_DELTA = -0.08f
    const val COMPLETE_DELTA = 0.05f
    const val REPEAT_DELTA = 0.08f
    const val MAX_EVENT_DELTA = 0.13f
    private const val EARLY_SKIP_RATIO = 0.5f

    fun deltaFor(
        skipped: Boolean,
        completed: Boolean,
        repeated: Boolean,
        msPlayed: Long,
        durationMs: Long
    ): Float {
        var delta = 0f
        if (repeated) {
            // Volver a empezar la misma pista pesa más que el corte anterior aunque haya
            // sido temprano (repetir es una señal explícita de gusto).
            delta += REPEAT_DELTA
            if (completed) delta += COMPLETE_DELTA
        } else if (completed) {
            delta += COMPLETE_DELTA
        } else if (skipped && isEarlySkip(msPlayed, durationMs)) {
            delta += SKIP_DELTA
        }
        return delta.coerceIn(-MAX_EVENT_DELTA, MAX_EVENT_DELTA)
    }

    fun apply(
        current: Map<String, LearnedWeight>,
        event: PlayEventEntity,
        repeated: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, LearnedWeight> {
        if (event.inVault) return current
        val delta = deltaFor(
            skipped = event.skipped,
            completed = event.completed,
            repeated = repeated,
            msPlayed = event.msPlayed,
            durationMs = event.durationMs
        )
        if (delta == 0f) return current
        var updated = current
        val artist = event.artist.trim()
        if (artist.isNotEmpty()) {
            updated = LearnedTasteWeights.adjust(
                current = updated,
                key = artist,
                displayName = artist,
                delta = delta,
                nowMs = nowMs
            )
        }
        val genre = event.genre.trim()
        if (genre.isNotEmpty()) {
            updated = LearnedTasteWeights.adjust(
                current = updated,
                key = LearnedTasteWeights.genreKey(genre),
                displayName = genre,
                delta = delta,
                nowMs = nowMs
            )
        }
        return updated
    }

    fun isEarlySkip(msPlayed: Long, durationMs: Long): Boolean {
        val played = msPlayed.coerceAtLeast(0L)
        if (durationMs <= 0L) return true
        return played < durationMs * EARLY_SKIP_RATIO
    }
}

/** Destino del aprendizaje automático (implementado por [LearnedTasteStore]). */
fun interface TasteLearningSink {
    suspend fun onPlaybackClosed(event: PlayEventEntity, repeated: Boolean)
}
