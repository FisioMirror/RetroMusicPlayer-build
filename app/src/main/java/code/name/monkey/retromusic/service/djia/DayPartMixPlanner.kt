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

import java.util.Calendar
import java.util.TimeZone

/**
 * DJ-B6 — Planificador por momento del día (100% local y determinista).
 *
 * A partir de la hora local elige un perfil de sesión sugerido: estado de ánimo, energía
 * objetivo y rango de BPM, más pistas de curación (deep cuts o throwbacks). El resultado
 * se aplica sobre las reglas actuales con [apply], que **preserva** la duración pedida,
 * los filtros de género/década/idioma y las reglas anti-fatiga.
 *
 * Reutiliza las franjas de [DayPart] definidas para el perfil de gustos (DJ-D1):
 *  - [DayPart.MADRUGADA] (0–5 h): calma, energía baja, deep cuts.
 *  - [DayPart.MANANA] (6–11 h): ánimo positivo, energía media.
 *  - [DayPart.TARDE] (12–17 h): energía alta.
 *  - [DayPart.NOCHE] (18–23 h): energía media-alta con throwbacks.
 */
object DayPartMixPlanner {

    /** Perfil sugerido para una franja horaria. */
    data class Suggestion(
        val dayPart: DayPart,
        val mood: DjIaEngine.Mood,
        val targetEnergy: Float,
        val minBpm: Int,
        val maxBpm: Int,
        val deepCuts: Boolean = false,
        val throwbacks: Boolean = false
    )

    /** Normaliza cualquier hora al rango 0..23 (por si llega 24 o un valor negativo). */
    fun normalizeHour(hourOfDay: Int): Int = Math.floorMod(hourOfDay, 24)

    /** Sugerencia para una hora del día cualquiera (se normaliza a 0..23). */
    fun forHour(hourOfDay: Int): Suggestion =
        forDayPart(TasteProfile.dayPartOf(normalizeHour(hourOfDay)))

    /** Sugerencia para una franja horaria concreta. */
    fun forDayPart(part: DayPart): Suggestion = when (part) {
        DayPart.MADRUGADA -> Suggestion(
            dayPart = part,
            mood = DjIaEngine.Mood.CALM,
            targetEnergy = 0.30f,
            minBpm = 60,
            maxBpm = 110,
            deepCuts = true
        )
        DayPart.MANANA -> Suggestion(
            dayPart = part,
            mood = DjIaEngine.Mood.HAPPY,
            targetEnergy = 0.65f,
            minBpm = 90,
            maxBpm = 140
        )
        DayPart.TARDE -> Suggestion(
            dayPart = part,
            mood = DjIaEngine.Mood.ENERGETIC,
            targetEnergy = 0.80f,
            minBpm = 110,
            maxBpm = 170
        )
        DayPart.NOCHE -> Suggestion(
            dayPart = part,
            mood = DjIaEngine.Mood.HAPPY,
            targetEnergy = 0.75f,
            minBpm = 100,
            maxBpm = 150,
            throwbacks = true
        )
    }

    /** Hora local (0..23) del instante [nowMs] en la zona [timeZone]. */
    fun hourOf(nowMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Int {
        val calendar = Calendar.getInstance(timeZone)
        calendar.timeInMillis = nowMs
        return calendar.get(Calendar.HOUR_OF_DAY)
    }

    /** Sugerencia para el instante [nowMs] en la zona [timeZone]. */
    fun forNow(nowMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Suggestion =
        forHour(hourOf(nowMs, timeZone))

    /**
     * Aplica la sugerencia de [part] sobre [rules].
     *
     * Se reemplazan ánimo, energía y rango de BPM. Los indicadores de curación se suman
     * (`||`): si el usuario ya había pedido deep cuts o throwbacks, no se apagan.
     * Se conservan duración máxima, filtros y reglas anti-fatiga.
     */
    fun apply(rules: DjIaEngine.MixRules, part: DayPart): DjIaEngine.MixRules {
        val suggestion = forDayPart(part)
        return rules.copy(
            targetMood = suggestion.mood,
            targetEnergy = suggestion.targetEnergy,
            minBpm = suggestion.minBpm,
            maxBpm = suggestion.maxBpm,
            deepCuts = rules.deepCuts || suggestion.deepCuts,
            throwbacks = rules.throwbacks || suggestion.throwbacks
        )
    }

    /** Aplica la sugerencia correspondiente al instante [nowMs] en la zona [timeZone]. */
    fun applyAt(
        rules: DjIaEngine.MixRules,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): DjIaEngine.MixRules = apply(rules, forNow(nowMs, timeZone).dayPart)
}
