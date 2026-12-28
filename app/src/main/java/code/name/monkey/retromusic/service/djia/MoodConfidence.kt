/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package code.name.monkey.retromusic.service.djia

import java.util.Locale

object MoodConfidence {
    data class Signal(
        val mood: DjIaEngine.Mood,
        val confidence: Float
    )

    fun analyze(title: String?, genre: String?): Signal {
        val lyric = DjIaEngine.analyzeLyrics(title)
        if (lyric.mood != DjIaEngine.Mood.UNKNOWN) {
            val confidence = (0.45f + lyric.wordCount.coerceAtMost(20) * 0.02f)
                .coerceAtMost(0.90f)
            return Signal(lyric.mood, confidence)
        }
        val genreMood = genreToMood(genre) ?: DjIaEngine.Mood.UNKNOWN
        return if (genreMood == DjIaEngine.Mood.UNKNOWN) {
            Signal(DjIaEngine.Mood.UNKNOWN, 0f)
        } else {
            Signal(genreMood, 0.65f)
        }
    }

    fun fromStored(mood: String, confidence: Float): Signal? {
        if (mood.isBlank() || confidence <= 0f) return null
        val parsed = runCatching {
            DjIaEngine.Mood.valueOf(mood.uppercase(Locale.ROOT))
        }.getOrNull() ?: return null
        return Signal(parsed, confidence.coerceIn(0f, 1f))
    }

    fun genreToMood(genre: String?): DjIaEngine.Mood? = when (genre.orEmpty().trim().lowercase()) {
        "pop", "dance", "disco", "funk", "electronic", "house", "techno", "trance",
        "edm", "electronic dance music" -> DjIaEngine.Mood.ENERGETIC
        "rock", "metal", "punk", "punk rock", "grunge", "heavy metal", "hard rock" ->
            DjIaEngine.Mood.ENERGETIC
        "hip hop", "rap", "trap" -> DjIaEngine.Mood.ENERGETIC
        "jazz", "blues", "soul", "rhythm and blues", "r&b", "gospel" ->
            DjIaEngine.Mood.ROMANTIC
        "classical", "ambient", "new-age", "lullaby", "relaxing" ->
            DjIaEngine.Mood.CALM
        "country", "folk", "bluegrass" -> DjIaEngine.Mood.CALM
        "reggae", "ska", "afrobeat", "latin", "salsa", "flamenco", "bossa nova" ->
            DjIaEngine.Mood.HAPPY
        "romantic", "love ballad" -> DjIaEngine.Mood.ROMANTIC
        "angry", "aggressive" -> DjIaEngine.Mood.AGGRESSIVE
        "sad" -> DjIaEngine.Mood.SAD
        else -> null
    }
}
