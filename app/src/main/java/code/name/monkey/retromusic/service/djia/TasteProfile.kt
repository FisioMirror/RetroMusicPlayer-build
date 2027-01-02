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
import code.name.monkey.retromusic.util.PreferenceUtil
import java.util.Calendar
import java.util.TimeZone

/**
 * DJ-D1 — Perfil de gustos local (opción C: contadores simples, sin nube ni tablas nuevas).
 *
 * Se calcula a partir de los eventos de reproducción ya existentes (`play_events` vía
 * [PlayEventRow]) y respeta la Regla 8: por defecto **ignora** los eventos del baúl privado.
 *
 * Ponderación por evento (penalización suave):
 *  - reproducción completa (`completed`): +1.0
 *  - skip rápido (`skipped` con menos de [QUICK_SKIP_MS] escuchados): -0.5
 *  - skip lento (`skipped` con más de [QUICK_SKIP_MS]): 0.0 (ni suma ni resta)
 *  - pausa / cierre parcial (`msPlayed > 0`): +0.5
 *
 * Los pesos se acumulan por artista y por género; solo se muestran los positivos,
 * ordenados de mayor a menor peso y con tope de [limit] entradas. Los eventos se
 * agrupan sin distinguir mayúsculas ni espacios sobrantes.
 *
 * @param dayParts peso acumulado por franja horaria (siempre están las 4 franjas).
 * @param mainDayPart franja con mayor peso positivo, o null si no hay ninguna.
 * @param activeDays días distintos con al menos un evento visible.
 * @param currentStreakDays días consecutivos hasta hoy o ayer (0 si la racha se cortó).
 * @param longestStreakDays racha más larga del período analizado.
 */
data class TasteProfile(
    val totalEvents: Int = 0,
    val completedEvents: Int = 0,
    val skippedEvents: Int = 0,
    val quickSkippedEvents: Int = 0,
    val topArtists: List<TasteWeight> = emptyList(),
    val topGenres: List<TasteWeight> = emptyList(),
    val dayParts: Map<DayPart, Float> = DayPart.entries.associateWith { 0f },
    val mainDayPart: DayPart? = null,
    val activeDays: Int = 0,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0
) {
    companion object {
        /** Un skip por debajo de este tiempo se considera "rápido" y penaliza. */
        const val QUICK_SKIP_MS = 30_000L

        const val WEIGHT_COMPLETED = 1.0f
        const val WEIGHT_PARTIAL = 0.5f
        const val WEIGHT_QUICK_SKIP = -0.5f

        /** Tope por defecto de artistas y géneros en el perfil. */
        const val DEFAULT_LIMIT = 5

        private const val DAY_MS = 86_400_000L

        /** Peso de un evento según cómo terminó. */
        fun weightOf(event: PlayEventRow): Float = when {
            event.completed -> WEIGHT_COMPLETED
            event.skipped ->
                if (event.msPlayed < QUICK_SKIP_MS) WEIGHT_QUICK_SKIP else 0f
            event.msPlayed > 0L -> WEIGHT_PARTIAL
            else -> 0f
        }

        /** Franja horaria para una hora del día (0..23). */
        fun dayPartOf(hourOfDay: Int): DayPart = when (hourOfDay) {
            in 0..5 -> DayPart.MADRUGADA
            in 6..11 -> DayPart.MANANA
            in 12..17 -> DayPart.TARDE
            else -> DayPart.NOCHE
        }

        /**
         * Arma el perfil a partir de los eventos dados.
         *
         * @param nowMs instante de referencia para la racha actual (inyectable en tests).
         * @param timeZone zona horaria para franjas y días (inyectable en tests).
         * @param includeVault si es false (default, Regla 8) descarta los eventos del baúl.
         * @param limit tope de artistas y géneros devueltos.
         */
        fun fromEvents(
            events: List<PlayEventRow>,
            nowMs: Long = System.currentTimeMillis(),
            timeZone: TimeZone = TimeZone.getDefault(),
            includeVault: Boolean = false,
            limit: Int = DEFAULT_LIMIT,
            // En tests JVM puros no hay Application/context: sin descartes persistidos.
            dismissedIds: Set<Long> = runCatching { PreferenceUtil.dismissedSongIds }
                .getOrDefault(emptySet())
        ): TasteProfile {
            val visible = if (includeVault) events else events.filterNot { it.inVault }
            val notDismissed = visible.filterNot { dismissedIds.contains(it.songId) }
            if (notDismissed.isEmpty()) {
                return TasteProfile()
            }

            val completedEvents = notDismissed.count { it.completed }
            val skippedEvents = notDismissed.count { it.skipped }
            val quickSkippedEvents = notDismissed.count { it.skipped && it.msPlayed < QUICK_SKIP_MS }

            val artistWeights = LinkedHashMap<String, Pair<String, Float>>()
            val genreWeights = LinkedHashMap<String, Pair<String, Float>>()
            val dayParts = DayPart.entries.associateWith { 0f }.toMutableMap()

            for (event in notDismissed) {
                val weight = weightOf(event)

                val artistName = event.artist.trim()
                if (artistName.isNotEmpty()) {
                    val key = artistName.lowercase()
                    val current = artistWeights[key]
                    artistWeights[key] = Pair(
                        current?.first ?: artistName,
                        (current?.second ?: 0f) + weight
                    )
                }

                val genreName = event.genre.trim()
                if (genreName.isNotEmpty()) {
                    val key = genreName.lowercase()
                    val current = genreWeights[key]
                    genreWeights[key] = Pair(
                        current?.first ?: genreName,
                        (current?.second ?: 0f) + weight
                    )
                }

                val part = dayPartOf(hourOfDay(event.startedAt, timeZone))
                dayParts[part] = (dayParts[part] ?: 0f) + weight
            }

            val topArtists = topPositive(artistWeights, limit)
            val topGenres = topPositive(genreWeights, limit)
            val mainDayPart = dayParts
                .filterValues { it > 0f }
                .maxByOrNull { it.value }
                ?.key

            val dayNumbers = notDismissed
                .map { dayNumber(it.startedAt, timeZone) }
                .distinct()
                .sorted()
            val activeDays = dayNumbers.size
            val longestStreakDays = longestStreak(dayNumbers)
            val currentStreakDays = currentStreak(dayNumbers, dayNumber(nowMs, timeZone))

            return TasteProfile(
                totalEvents = notDismissed.size,
                completedEvents = completedEvents,
                skippedEvents = skippedEvents,
                quickSkippedEvents = quickSkippedEvents,
                topArtists = topArtists,
                topGenres = topGenres,
                dayParts = dayParts,
                mainDayPart = mainDayPart,
                activeDays = activeDays,
                currentStreakDays = currentStreakDays,
                longestStreakDays = longestStreakDays
            )
        }

        /** Convierte el mapa clave→(nombre visible, peso) en el top de pesos positivos. */
        private fun topPositive(
            weights: Map<String, Pair<String, Float>>,
            limit: Int
        ): List<TasteWeight> = weights.values
            .filter { it.second > 0f }
            .map { TasteWeight(it.first, it.second) }
            .sortedWith(
                compareByDescending<TasteWeight> { it.weight }
                    .thenBy { it.name.lowercase() }
            )
            .take(limit.coerceAtLeast(0))

        private fun hourOfDay(ms: Long, timeZone: TimeZone): Int {
            val calendar = Calendar.getInstance(timeZone)
            calendar.timeInMillis = ms
            return calendar.get(Calendar.HOUR_OF_DAY)
        }

        /** Día calendario (epoch-day) en la zona horaria dada. */
        private fun dayNumber(ms: Long, timeZone: TimeZone): Long {
            val local = ms + timeZone.getOffset(ms).toLong()
            return Math.floorDiv(local, DAY_MS)
        }

        private fun longestStreak(sortedDays: List<Long>): Int {
            var longest = 0
            var current = 0
            var previous: Long? = null
            for (day in sortedDays) {
                current = if (previous != null && day == previous + 1L) current + 1 else 1
                if (current > longest) longest = current
                previous = day
            }
            return longest
        }

        private fun currentStreak(sortedDays: List<Long>, today: Long): Int {
            val last = sortedDays.lastOrNull() ?: return 0
            if (last != today && last != today - 1L) return 0
            var streak = 1
            var index = sortedDays.size - 2
            while (index >= 0 && sortedDays[index] == sortedDays[index + 1] - 1L) {
                streak++
                index--
            }
            return streak
        }
    }
}

/** Nombre y peso acumulado de un artista o género en el perfil de gustos. */
data class TasteWeight(
    val name: String,
    val weight: Float
)

/** Franja horaria del día usada por el perfil de gustos. */
enum class DayPart {
    MADRUGADA,
    MANANA,
    TARDE,
    NOCHE
}
