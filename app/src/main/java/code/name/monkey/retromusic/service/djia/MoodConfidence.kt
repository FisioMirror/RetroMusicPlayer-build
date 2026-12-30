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

import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import java.util.Locale

object MoodConfidence {
    data class Signal(
        val mood: DjIaEngine.Mood,
        val confidence: Float
    )

    /**
     * Señales de audio locales (D3) que refinan el mood cuando el título/letra no alcanzan.
     *
     * - [energy] 0..1 derivada de BPM/etiquetas o DSP.
     * - [bpm] -1 si no se pudo estimar.
     * - [loudness] LUFS/ReplayGain; -999/NaN si no está disponible.
     */
    data class AudioSignals(
        val energy: Float,
        val bpm: Int = -1,
        val loudness: Float = -999f
    ) {
        companion object {
            fun fromFeature(feature: DjAudioFeaturesEntity?): AudioSignals? {
                feature ?: return null
                if (!feature.energy.isFinite()) return null
                return AudioSignals(
                    energy = feature.energy,
                    bpm = feature.bpm,
                    loudness = feature.loudness
                )
            }
        }
    }

    private const val GENRE_CONFIDENCE = 0.65f
    private const val LYRICS_MIN_CONFIDENCE = 0.55f
    private const val AUDIO_MIN_CONFIDENCE = 0.52f
    private const val AUDIO_MAX_CONFIDENCE = 0.76f

    /**
     * Analiza el mood con cuatro fuentes locales: letra real, título, género y audio.
     *
     * Prioridad:
     *  1. Letra real (`lyrics`) o, si no hay, el título ([DjIaEngine.analyzeLyrics]).
     *  2. Si no hay señal textual, se combinan género y [audio]. Si coinciden, la confianza
     *     sube; si discrepan, gana la señal más confiable (el audio solo supera al género
     *     cuando la energía/BPM son claramente extremos).
     *
     * Nunca consulta la red y es determinista. La firma de dos argumentos conserva el
     * comportamiento histórico (título → género → UNKNOWN).
     */
    fun analyze(
        title: String?,
        genre: String?,
        lyrics: String? = null,
        audio: AudioSignals? = null
    ): Signal {
        val titleSignal = textualSignal(DjIaEngine.analyzeLyrics(title), minConf = 0.45f, step = 0.02f, cap = 0.90f)
        val lyricsSignal = textualSignal(DjIaEngine.analyzeLyrics(lyrics), minConf = LYRICS_MIN_CONFIDENCE, step = 0.015f, cap = 0.92f)

        if (lyricsSignal != null || titleSignal != null) {
            return combineTextual(lyricsSignal, titleSignal)
        }

        val genreMood = genreToMood(genre)?.let { Signal(it, GENRE_CONFIDENCE) }
        val audioSignal = audioSignal(audio)
        return combineFallback(genreMood, audioSignal)
    }

    private fun textualSignal(
        insight: DjIaEngine.LyricsInsight,
        minConf: Float,
        step: Float,
        cap: Float
    ): Signal? {
        if (insight.mood == DjIaEngine.Mood.UNKNOWN) return null
        val confidence = (minConf + insight.wordCount.coerceAtMost(20) * step).coerceAtMost(cap)
        return Signal(insight.mood, confidence)
    }

    private fun combineTextual(lyrics: Signal?, title: Signal?): Signal {
        if (lyrics != null && title != null) {
            return if (lyrics.mood == title.mood) {
                Signal(lyrics.mood, (maxOf(lyrics.confidence, title.confidence) + 0.06f).coerceAtMost(0.95f))
            } else {
                // La letra real manda cuando el título sugiere otra cosa.
                Signal(lyrics.mood, lyrics.confidence)
            }
        }
        return lyrics ?: title!!
    }

    private fun audioSignal(audio: AudioSignals?): Signal? {
        if (audio == null) return null
        val energy = audio.energy.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return null
        val bpm = audio.bpm
        val highBpm = bpm in 130..220
        val lowBpm = bpm in 45..85
        val loudBoost = if (audio.loudness.isFinite() && audio.loudness > -6f && audio.loudness < 20f) 0.04f else 0f
        return when {
            energy >= 0.72f || (highBpm && energy >= 0.5f) -> {
                val intensity = (energy - 0.5f).coerceIn(0f, 0.5f) / 0.5f
                Signal(
                    DjIaEngine.Mood.ENERGETIC,
                    (AUDIO_MIN_CONFIDENCE + intensity * 0.20f + loudBoost)
                        .coerceAtMost(AUDIO_MAX_CONFIDENCE)
                )
            }
            energy <= 0.28f || (lowBpm && energy <= 0.45f) -> {
                val softness = (0.5f - energy).coerceIn(0f, 0.5f) / 0.5f
                Signal(
                    DjIaEngine.Mood.CALM,
                    (AUDIO_MIN_CONFIDENCE + softness * 0.20f)
                        .coerceAtMost(AUDIO_MAX_CONFIDENCE)
                )
            }
            else -> null
        }
    }

    private fun combineFallback(genre: Signal?, audio: Signal?): Signal {
        if (genre == null && audio == null) return Signal(DjIaEngine.Mood.UNKNOWN, 0f)
        if (genre == null) return audio!!
        if (audio == null) return genre
        return if (genre.mood == audio.mood) {
            Signal(genre.mood, (maxOf(genre.confidence, audio.confidence) + 0.10f).coerceAtMost(0.88f))
        } else if (audio.confidence > genre.confidence) {
            audio
        } else {
            // Discrepancia con señal débil: se conserva el género pero con menos confianza.
            Signal(genre.mood, (genre.confidence * 0.85f).coerceAtLeast(0.35f))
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
