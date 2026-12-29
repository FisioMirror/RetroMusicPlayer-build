/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixAudioFeatures
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixBlock
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixRules

/** Curaduría temporal de bloques sobre el generador determinista de Smart Mix. */
object DjBlockCurator {
    data class DjBlockSession(
        val blocks: List<MixBlock>,
        val totalMinutes: Int,
        val dayPart: DayPart,
        val suggestion: DayPartMixPlanner.Suggestion,
        val mixResult: DjIaEngine.MixResult
    )

    fun curate(
        candidates: List<Song>,
        rules: MixRules,
        nowMs: Long = System.currentTimeMillis(),
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        featuresBySongId: Map<Long, MixAudioFeatures> = emptyMap(),
        artistFatigue: Map<String, Float> = emptyMap(),
        playCountBySongId: Map<Long, Int> = emptyMap(),
        deepCutIds: Set<Long> = emptySet(),
        throwbackIds: Set<Long> = emptySet(),
        playCountByName: Map<String, Int> = emptyMap(),
        learnedWeights: Map<String, LearnedWeight> = emptyMap(),
        excludeSongIds: Set<Long> = emptySet(),
        seed: Long = 0xC0FFEE,
        applyDayPart: Boolean = true
    ): DjBlockSession {
        val dayPart = TasteProfile.dayPartOf(DayPartMixPlanner.hourOf(nowMs, timeZone))
        val suggestion = DayPartMixPlanner.forDayPart(dayPart)
        val baseRules = if (applyDayPart) DayPartMixPlanner.apply(rules, dayPart) else rules
        val effectiveRules = baseRules.copy(
            deepCuts = rules.deepCuts || deepCutIds.isNotEmpty(),
            throwbacks = rules.throwbacks || throwbackIds.isNotEmpty()
        )
        val result = SmartMixGenerator.generateMixResult(
            candidates = candidates,
            rules = effectiveRules,
            seed = seed,
            featuresBySongId = featuresBySongId,
            playCountByName = playCountByName,
            artistFatigue = artistFatigue,
            playCountBySongId = playCountBySongId,
            learnedWeights = learnedWeights,
            excludeSongIds = excludeSongIds,
            nowMs = nowMs
        )
        return DjBlockSession(
            blocks = result.blocks,
            totalMinutes = result.totalMinutes,
            dayPart = dayPart,
            suggestion = suggestion,
            mixResult = result
        )
    }
}
