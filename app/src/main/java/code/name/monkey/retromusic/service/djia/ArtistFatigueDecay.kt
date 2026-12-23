/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.repository.PlayEventRow
import kotlin.math.pow

/**
 * DJ-B4 — Decaimiento temporal del historial anti-fatiga (100% local y determinista).
 *
 * El filtro anti-fatiga de [DjIaEngine.buildMix] solo mira el artista/álbum inmediatamente
 * anterior. Este objeto aporta una penalización suave por artista en función de lo
 * escuchado en las últimas horas: cada reproducción reciente (completa o parcial) pesa
 * según su antigüedad con vida media [Config.halfLifeMs] y se descuenta del score de mezcla.
 *
 * Reglas:
 *  - Los skips rápidos (peso negativo en [TasteProfile.weightOf]) **no** penalizan.
 *  - Los eventos fuera de la ventana o con fecha futura se ignoran.
 *  - Respeta la Regla 8: por defecto descarta los eventos del baúl privado.
 *  - La penalización por artista se topa en [Config.maxPenalty] para no excluir nunca.
 */
object ArtistFatigueDecay {

    /** Ventana por defecto del historial reciente: 6 horas. */
    const val DEFAULT_WINDOW_MS = 6L * 60L * 60L * 1000L

    /** Vida media por defecto: 2 horas (a las 2 h el peso se reduce a la mitad). */
    const val DEFAULT_HALF_LIFE_MS = 2L * 60L * 60L * 1000L

    data class Config(
        val windowMs: Long = DEFAULT_WINDOW_MS,
        val halfLifeMs: Long = DEFAULT_HALF_LIFE_MS,
        val penaltyScale: Float = 0.25f,
        val maxPenalty: Float = 0.5f
    )

    /** Normaliza el nombre de artista (sin espacios sobrantes, en minúsculas). */
    fun normalizeArtist(name: String): String? =
        name.trim().lowercase().takeIf { it.isNotEmpty() }

    /**
     * Penalizaciones por artista (clave normalizada, valor 0..maxPenalty) para [events].
     *
     * @param nowMs instante de referencia (inyectable en tests).
     * @param includeVault si es false (default, Regla 8) ignora los eventos del baúl.
     */
    fun penalties(
        events: List<PlayEventRow>,
        nowMs: Long,
        includeVault: Boolean = false,
        config: Config = Config()
    ): Map<String, Float> {
        if (config.windowMs <= 0L || config.halfLifeMs <= 0L) return emptyMap()
        if (config.penaltyScale <= 0f || config.maxPenalty <= 0f) return emptyMap()
        val from = nowMs - config.windowMs
        val accumulated = HashMap<String, Float>()
        for (event in events) {
            if (!includeVault && event.inVault) continue
            if (event.startedAt < from || event.startedAt > nowMs) continue
            val weight = TasteProfile.weightOf(event)
            if (weight <= 0f) continue
            val key = normalizeArtist(event.artist) ?: continue
            val ageMs = (nowMs - event.startedAt).coerceAtLeast(0L)
            val decay = 0.5.pow(ageMs.toDouble() / config.halfLifeMs.toDouble()).toFloat()
            accumulated[key] = (accumulated[key] ?: 0f) + weight * decay
        }
        val result = LinkedHashMap<String, Float>()
        for ((key, value) in accumulated) {
            val penalty = (value * config.penaltyScale).coerceAtMost(config.maxPenalty)
            if (penalty > 0f) result[key] = penalty
        }
        return result
    }

    /** Penalización para un nombre de artista, o 0 si no tiene historial reciente. */
    fun penaltyFor(penalties: Map<String, Float>, artistName: String): Float =
        normalizeArtist(artistName)?.let { penalties[it] } ?: 0f
}
