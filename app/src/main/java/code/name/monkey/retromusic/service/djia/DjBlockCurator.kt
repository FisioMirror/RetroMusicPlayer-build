package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixBlock
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixRules
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixAudioFeatures

/**
 * DJ-B6 — Curaduría temporal pura: selecciona bloques de canciones (warm-up / main set /
 * wind-down) cumpliendo una duración objetivo + momento del día + energía/ánimo +
 * preferencias de usuario.
 *
 * Reusa [DayPartMixPlanner] para el perfil por franja horaria y [MixRules] para las reglas
 * de mezcla (duración exacta, anti-fatiga, filtros). Es 100% puro: sin Android, sin red,
 * sin `Random`, mismo input → mismo output.
 *
 * Cableado pendiente: usar [curate] en `DjSessionActivity` cuando el usuario pida un bloque
 * temporal ("45 min para correr", "enfoque de la mañana"); validar en dispositivo.
 */
object DjBlockCurator {

    /** Sesión de bloques curada. */
    data class DjBlockSession(
        val blocks: List<MixBlock>,      // warm-up → main set → wind-down
        val totalMinutes: Int,
        val dayPart: DayPart,
        val suggestion: DayPartMixPlanner.Suggestion
    )

    /**
     * Curatea bloques de canciones para un momento del día.
     *
     * @param candidates canciones candidatas (ya filtradas: sin baúl si corresponde).
     * @param rules reglas de mezcla (maxMinutes = duración objetivo, avoidSameArtist/Album, filtros).
     * @param nowMs instante de referencia (inyectable en tests) para calcular el dayPart.
     * @param timeZone zona horaria para el dayPart.
     * @param featuresBySongId features de audio por id (ausentes = neutrales).
     * @param artistFatigue penalización suave por artista (desde [ArtistFatigueDecay]).
     * @param playCountBySongId veces reproducidas por canción (deep cuts).
     * @param deepCutIds ids de cortes profundos.
     * @param throwbackIds ids de temas viejos.
     * @return [DjBlockSession] con bloques cuya duración acumulada se acerca a maxMinutes
     *         sin excederla, respetando anti-fatiga y filtros.
     */
    fun curate(
        candidates: List<Song>,
        rules: MixRules,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        featuresBySongId: Map<Long, MixAudioFeatures> = emptyMap(),
        artistFatigue: Map<String, Float> = emptyMap(),
        playCountBySongId: Map<Long, Int> = emptyMap(),
        deepCutIds: Set<Long> = emptySet(),
        throwbackIds: Set<Long> = emptySet()
    ): DjBlockSession {
        val dayPart = TasteProfile.dayPartOf(DayPartMixPlanner.hourOf(nowMs, timeZone))
        val suggestion = DayPartMixPlanner.forDayPart(dayPart)

        // Aplicar el perfil del día a las reglas (energía, BPM, ánimo, deepCuts/throwbacks del perfil).
        val effectiveRules = DayPartMixPlanner.apply(rules, dayPart)
            .copy(
                deepCuts = rules.deepCuts || deepCutIds.isNotEmpty(),
                throwbacks = rules.throwbacks || throwbackIds.isNotEmpty()
            )

        // Usar el motor puro de DjIaEngine.buildMix para seleccionar canciones.
        val result = DjIaEngine.buildMix(
            candidates = candidates,
            rules = effectiveRules,
            playCountByName = emptyMap(),
            featuresBySongId = featuresBySongId,
            artistFatigue = artistFatigue,
            playCountBySongId = playCountBySongId
        )

        return DjBlockSession(
            blocks = result.blocks,
            totalMinutes = result.totalMinutes,
            dayPart = dayPart,
            suggestion = suggestion
        )
    }
}
