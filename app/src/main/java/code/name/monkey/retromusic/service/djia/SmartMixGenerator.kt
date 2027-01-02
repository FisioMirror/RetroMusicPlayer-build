/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixAudioFeatures
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixRules
import code.name.monkey.retromusic.service.djia.DjIaEngine.Mood

/** Generador determinista de Smart Mixes sobre [DjIaEngine.buildMix]. */
object SmartMixGenerator {
    data class SmartMixResult(
        val songs: List<Song>,
        val title: String,
        val totalMinutes: Int,
        val skippedByRule: Int,
        val seedUsed: Long
    )

    private const val DEFAULT_SEED: Long = 0xC0FFEE

    fun generate(
        candidates: List<Song>,
        rules: MixRules,
        seed: Long = DEFAULT_SEED,
        featuresBySongId: Map<Long, MixAudioFeatures> = emptyMap(),
        playCountBySongId: Map<Long, Int> = emptyMap(),
        artistFatigue: Map<String, Float> = emptyMap(),
        excludeSongIds: Set<Long> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        playCountByName: Map<String, Int> = emptyMap(),
        learnedWeights: Map<String, LearnedWeight> = emptyMap()
    ): SmartMixResult {
        val effectiveSeed = if (seed == 0L) DEFAULT_SEED else seed
        val result = generateMixResult(
            candidates = candidates,
            rules = rules,
            seed = effectiveSeed,
            featuresBySongId = featuresBySongId,
            playCountByName = playCountByName,
            artistFatigue = artistFatigue,
            playCountBySongId = playCountBySongId,
            learnedWeights = learnedWeights,
            excludeSongIds = excludeSongIds,
            nowMs = nowMs
        )
        return SmartMixResult(
            songs = result.songs,
            title = sessionTitle(rules, result.songs.size),
            totalMinutes = result.totalMinutes,
            skippedByRule = result.skippedByRule,
            seedUsed = effectiveSeed
        )
    }

    /** Devuelve el resultado completo, incluidos bloques, título y pesos aprendidos. */
    fun generateMixResult(
        candidates: List<Song>,
        rules: MixRules,
        seed: Long = DEFAULT_SEED,
        featuresBySongId: Map<Long, MixAudioFeatures> = emptyMap(),
        playCountByName: Map<String, Int> = emptyMap(),
        artistFatigue: Map<String, Float> = emptyMap(),
        playCountBySongId: Map<Long, Int> = emptyMap(),
        learnedWeights: Map<String, LearnedWeight> = emptyMap(),
        excludeSongIds: Set<Long> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): DjIaEngine.MixResult {
        val effectiveSeed = if (seed == 0L) DEFAULT_SEED else seed
        val filtered = candidates
            .filter { it.duration > 0L && it.id !in excludeSongIds }
            .distinctBy { it.id }
        val shuffled = shuffleDeterminista(filtered, effectiveSeed)
        return DjIaEngine.buildMix(
            candidates = shuffled,
            rules = rules,
            playCountByName = playCountByName,
            featuresBySongId = featuresBySongId,
            artistFatigue = artistFatigue,
            playCountBySongId = playCountBySongId,
            learnedWeights = learnedWeights,
            variationSeed = effectiveSeed
        )
    }

    private fun shuffleDeterminista(candidates: List<Song>, seed: Long): List<Song> {
        var state = seed
        val arr = candidates.toMutableList()
        for (i in arr.size - 1 downTo 1) {
            state = state * 6364136223846793005L + 1442695040888963407L
            val j = (state ushr 33).toInt() % (i + 1)
            val tmp = arr[i]
            arr[i] = arr[j]
            arr[j] = tmp
        }
        return arr
    }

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
