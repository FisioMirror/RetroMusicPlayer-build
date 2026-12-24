package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixAudioFeatures
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixRules
import code.name.monkey.retromusic.service.djia.DjIaEngine.Mood

/**
 * DJ-B2 — Generador puro de Smart Mixes determinista.
 *
 * Wrapper sobre [DjIaEngine.buildMix] que añade una semilla inyectada para
 * desempates reproducibles y un título determinista. Reusa toda la lógica de
 * puntuación, anti-fatiga, deep cuts y throwbacks del motor DJ IA existente.
 *
 * Reglas de seguridad:
 *  - 100% puro: sin imports de Android, sin Room, sin red, sin `Random`.
 *  - Toda la aleatoriedad es una semilla inyectada (`seed`) usada solo para
 *    romper empates de forma reproducible (no `Math.random` ni `kotlin.random`).
 *  - Campos ausentes (BPM, energía, género, idioma, año) son neutrales, nunca excluyen.
 *  - Respeta `avoidSameArtist` / `avoidSameAlbum` entre canciones consecutivas.
 *  - Corta por `maxMinutes` sin exceder.
 *
 * Cableado pendiente: usar [generate] en `DjSessionActivity` cuando el usuario pida un
 * Smart Mix ("gym", "enfoque", "fiesta", etc.); validar en dispositivo.
 */
object SmartMixGenerator {

    /** Resultado de una mezcla Smart Mix. */
    data class SmartMixResult(
        val songs: List<Song>,
        val title: String,
        val totalMinutes: Int,
        val skippedByRule: Int,
        val seedUsed: Long
    )

    /** Semilla por defecto cuando no se provee una. */
    private const val DEFAULT_SEED: Long = 0xC0FFEE

    /**
     * Genera una Smart Mix ordenada reutilizando [DjIaEngine.buildMix].
     *
     * @param candidates lista de canciones disponibles (ya filtrada: sin baúl si corresponde).
     * @param rules reglas de mezcla (mood, energía, minutos, género, década, BPM, idioma, deepCuts, throwbacks).
     * @param seed semilla para desempates deterministas (0 = default).
     * @param featuresBySongId features de audio por id (ausentes = neutrales).
     * @param playCountBySongId veces reproducidas por canción (deep cuts).
     * @param artistFatigue penalización suave por artista (desde [ArtistFatigueDecay]).
     * @param excludeSongIds ids a excluir (sesión actual, recientes).
     * @param nowMs instante de referencia (inyectable en tests).
     */
    fun generate(
        candidates: List<Song>,
        rules: MixRules,
        seed: Long = DEFAULT_SEED,
        featuresBySongId: Map<Long, MixAudioFeatures> = emptyMap(),
        playCountBySongId: Map<Long, Int> = emptyMap(),
        artistFatigue: Map<String, Float> = emptyMap(),
        excludeSongIds: Set<Long> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): SmartMixResult {
        val effectiveSeed = if (seed == 0L) DEFAULT_SEED else seed

        // 1. Filtrar y dedupe por id, excluir ids pedidos.
        val filtered = candidates
            .filter { it.duration > 0L && it.id !in excludeSongIds }
            .distinctBy { it.id }

        // 1b. Reordenar determinísticamente con la semilla para romper empates reales
        //     en el scoring de DjIaEngine.buildMix (sortedWith es estable, así que el
        //     orden de entrada influye en qué canción gana un empate de puntuación).
        val shuffled = shuffleDeterminista(filtered, effectiveSeed)

        // 2. Usar DjIaEngine.buildMix para toda la lógica de scoring/selección.
        val result = DjIaEngine.buildMix(
            candidates = shuffled,
            rules = rules,
            playCountByName = emptyMap(),
            featuresBySongId = featuresBySongId,
            artistFatigue = artistFatigue,
            playCountBySongId = playCountBySongId
        )

        val title = sessionTitle(rules, result.songs.size)
        return SmartMixResult(
            result.songs,
            title,
            result.totalMinutes,
            result.skippedByRule,
            effectiveSeed
        )
    }

    /** Reordena determinísticamente [candidates] usando [seed] (LCG, sin Random). */
    private fun shuffleDeterminista(candidates: List<Song>, seed: Long): List<Song> {
        var state = seed
        val arr = candidates.toMutableList()
        for (i in arr.size - 1 downTo 1) {
            state = (state * 6364136223846793005L + 1442695040888963407L)
            val j = (state ushr 33).toInt() % (i + 1)
            val tmp = arr[i]
            arr[i] = arr[j]
            arr[j] = tmp
        }
        return arr
    }

    /** Título determinista de la mezcla (mood + duración + conteo). */
    private fun sessionTitle(rules: MixRules, count: Int): String {
        val moodPart = when (rules.targetMood) {
            Mood.HAPPY -> "Feliz"
            Mood.SAD -> "Triste"
            Mood.CALM -> "Calma"
            Mood.ENERGETIC -> "Energía"
            Mood.AGGRESSIVE -> "Fuerte"
            Mood.ROMANTIC -> "Romántico"
            Mood.UNKNOWN -> ""
        }
        return "${if (moodPart.isNotEmpty()) moodPart + " · " else ""}${rules.maxMinutes} min · $count canciones"
    }
}
