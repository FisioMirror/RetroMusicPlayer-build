/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song

/**
 * DJ IA — Plan C (100% determinista, dentro del APK, sin descargas ni LLM).
 *
 * Motor puro de reglas: analiza letra/título para mood y energía, detecta versiones
 * (Live/Acoustic/Remix...), arma sesiones con reglas anti-fatiga y titula bloques.
 * Es la capa que SIEMPRE funciona aunque el Pack DJ-LLM no esté descargado (Regla de voz A/B/C).
 * Cuando se integre el LLM (Planes A/B), este motor sigue siendo el fallback.
 */
object DjIaEngine {

    /** Mood resultante del análisis determinista. */
    enum class Mood { HAPPY, SAD, CALM, ENERGETIC, AGGRESSIVE, ROMANTIC, UNKNOWN }

    data class LyricsInsight(
        val mood: Mood,
        val energy: Float,      // 0..1
        val keywords: List<String>,
        val wordCount: Int
    )

    data class VersionInfo(
        val isLive: Boolean,
        val isAcoustic: Boolean,
        val isRemix: Boolean,
        val isInstrumental: Boolean,
        val label: String
    )

    /** Dictámenes de palabras clave, en español e inglés (biblioteca del usuario suele ser mixta). */
    private val HAPPY = listOf("happy", "joy", "smile", "dance", "party", "love", "sun", "feliz", "alegr", "bailar", "amor", "sonr")
    private val SAD = listOf("sad", "cry", "tears", "alone", "miss", "goodbye", "triste", "llor", "soledad", "extrañ", "adiós", "pena")
    private val CALM = listOf("calm", "quiet", "sleep", "peace", "soft", "slow", "tranquil", "silenc", "dormir", "paz", "suave", "lento")
    private val ENERGETIC = listOf("energy", "run", "jump", "loud", "fast", "power", "energ", "correr", "saltar", "fuerte", "rápido", "fuego")
    private val AGGRESSIVE = listOf("rage", "war", "hate", "fight", "blood", "broken", "rabia", "guerra", "odio", "pelea", "sangre", "roto")
    private val ROMANTIC = listOf("love", "kiss", "heart", "you", "together", "amor", "beso", "corazón", "juntos", "querer")

    private val STOP_WORDS = setOf(
        "the", "a", "an", "and", "or", "de", "la", "el", "los", "las", "y", "o", "que", "en", "un", "una"
    )

    /**
     * Analiza un texto de letras (LRC ya limpio o plano) y devuelve mood determinista.
     * No usa red: ideal para el fallback sin Pack DJ-LLM.
     */
    fun analyzeLyrics(lyrics: String?): LyricsInsight {
        if (lyrics.isNullOrBlank()) return LyricsInsight(Mood.UNKNOWN, 0.5f, emptyList(), 0)
        // Quitar timestamps [mm:ss.xx] del LRC antes de contar palabras.
        val clean = lyrics.replace(Regex("""\[\d{1,3}:\d{2}(?:\.\d+)?\]"""), " ")
        val tokens = clean.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 2 && it !in STOP_WORDS }
        if (tokens.isEmpty()) return LyricsInsight(Mood.UNKNOWN, 0.5f, emptyList(), 0)

        fun score(words: List<String>) = words.count { w -> tokens.any { it.startsWith(w) || it.contains(w) } }

        val scores = mapOf(
            Mood.HAPPY to score(HAPPY),
            Mood.SAD to score(SAD),
            Mood.CALM to score(CALM),
            Mood.ENERGETIC to score(ENERGETIC),
            Mood.AGGRESSIVE to score(AGGRESSIVE),
            Mood.ROMANTIC to score(ROMANTIC)
        )
        val best = scores.maxByOrNull { it.value }
        val mood = if (best != null && best.value > 0) best.key else Mood.UNKNOWN
        val energy = when (mood) {
            Mood.ENERGETIC, Mood.AGGRESSIVE -> 0.85f
            Mood.HAPPY, Mood.ROMANTIC -> 0.65f
            Mood.SAD -> 0.35f
            Mood.CALM -> 0.2f
            Mood.UNKNOWN -> 0.5f
        }
        val keywords = tokens.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }
            .take(6)
            .map { it.key }
        return LyricsInsight(mood, energy, keywords, tokens.size)
    }

    /** Detecta versiones por título/álbum: sirve para no mezclar una versión acústica en un bloque高能. */
    fun detectVersion(title: String, album: String = ""): VersionInfo {
        val text = "$title $album".lowercase()
        val isLive = listOf("live", "en vivo", "directo").any { text.contains(it) }
        val isAcoustic = listOf("acoustic", "unplugged", "acústico").any { text.contains(it) }
        val isRemix = listOf("remix", "mix", "edit", "version", "versión").any { text.contains(it) }
        val isInstrumental = listOf("instrumental", "karaoke").any { text.contains(it) }
        val label = when {
            isLive -> "Live"
            isAcoustic -> "Acoustic"
            isRemix -> "Remix"
            isInstrumental -> "Instrumental"
            else -> "Original"
        }
        return VersionInfo(isLive, isAcoustic, isRemix, isInstrumental, label)
    }

    data class MixRules(
        val targetMood: Mood = Mood.UNKNOWN,
        val targetEnergy: Float = 0.5f,           // 0..1
        val maxMinutes: Int = 45,
        val avoidSameArtist: Boolean = true,
        val avoidSameAlbum: Boolean = true,
        val deepCuts: Boolean = false,            // priorizar canciones poco reproducidas
        val throwbacks: Boolean = false,          // priorizar años antiguos
        val targetGenre: String = "",
        val targetDecade: Int? = null,
        val minBpm: Int? = null,
        val maxBpm: Int? = null,
        val targetLanguage: String = ""
    )

    data class MixResult(
        val songs: List<Song>,
        val title: String,
        val totalMinutes: Int,
        val skippedByRule: Int,
        val blocks: List<MixBlock> = emptyList()
    )

    enum class MixPhase { WARM_UP, MAIN_SET, WIND_DOWN }

    data class MixBlock(
        val phase: MixPhase,
        val songs: List<Song>
    )

    data class MixAudioFeatures(
        val bpm: Int = -1,
        val energy: Float = 0f,
        val mood: String = "",
        val genre: String = "",
        val year: Int = -1,
        val language: String = ""
    )

    /**
     * Arma una sesión con reglas anti-fatiga: no repite artista/álbum seguido, balancea energía
     * hacia [rules.targetEnergy] y respeta duración exacta. 100% local.
     *
     * @param playCountByName veces reproducidas (para deep cuts / throwbacks).
     * @param artistFatigue penalización suave por artista (clave normalizada, 0..1) calculada
     *   con [ArtistFatigueDecay] sobre el historial reciente; vacía por defecto.
     * @param playCountBySongId veces reproducidas por canción (deep cuts con historial real);
     *   los ids ausentes caen al conteo por artista de [playCountByName].
     */
    fun buildMix(
        candidates: List<Song>,
        rules: MixRules,
        playCountByName: Map<String, Int> = emptyMap(),
        featuresBySongId: Map<Long, MixAudioFeatures> = emptyMap(),
        artistFatigue: Map<String, Float> = emptyMap(),
        playCountBySongId: Map<Long, Int> = emptyMap(),
        learnedWeights: Map<String, LearnedWeight> = emptyMap(),
        variationSeed: Long = 0L
    ): MixResult {
        var lastArtist = -1L
        var lastAlbum = -1L
        var accumulatedMs = 0L
        val skippedByRule = mutableSetOf<Long>()
        val remaining = candidates.filter { it.duration > 0L }.distinctBy { it.id }.toMutableList()
        val remainingIds = remaining.mapTo(HashSet()) { it.id }
        val durationLimitMs = rules.maxMinutes.coerceAtLeast(0) * 60_000L
        val phaseTargets = listOf(
            MixPhase.WARM_UP to (rules.targetEnergy * 0.65f).coerceIn(0.2f, 0.65f),
            MixPhase.MAIN_SET to rules.targetEnergy.coerceIn(0f, 1f),
            MixPhase.WIND_DOWN to (rules.targetEnergy * 0.35f).coerceIn(0.1f, 0.45f)
        )
        val phaseShares = listOf(0.2f, 0.6f, 0.2f)
        val blocks = mutableListOf<MixBlock>()

        fun deepCutBonus(song: Song): Float {
            if (!rules.deepCuts) return 0f
            val plays = playCountBySongId[song.id] ?: return 0f
            if (plays <= 0) return 0f
            return 0.05f * plays.coerceAtMost(10)
        }

        // El orden por energía se calcula una sola vez por energía de fase y se cachea:
        // antes se reordenaba toda la biblioteca (mixScore + analyzeLyrics) en cada canción
        // elegida, y con ~1470 temas tardaba más de un minuto en el teléfono.
        val orderedCache = HashMap<Float, List<Song>>()
        fun ordered(targetEnergy: Float): List<Song> = orderedCache.getOrPut(targetEnergy) {
            remaining.map { song ->
                val features = featuresBySongId[song.id]
                val baseScore = song.mixScore(rules, targetEnergy, features) -
                    ArtistFatigueDecay.penaltyFor(artistFatigue, song.artistName) -
                    deepCutBonus(song) +
                    variationScore(variationSeed, song.id)
                val artistMult = LearnedTasteWeights.multiplierFor(learnedWeights, song.artistName)
                val genreMult = LearnedTasteWeights.multiplierFor(
                    learnedWeights,
                    LearnedTasteWeights.genreKey(features?.genre.orEmpty())
                )
                song to ((baseScore * artistMult * genreMult).coerceIn(0f, 2f))
            }.sortedWith(
                compareBy<Pair<Song, Float>> { -it.second }
                    .thenBy { pair ->
                        val song = pair.first
                        if (rules.deepCuts) {
                            playCountBySongId[song.id] ?:
                                (playCountByName[song.artistName.lowercase()] ?: 0)
                        } else 0
                    }
                    .thenBy { pair ->
                        val song = pair.first
                        if (rules.throwbacks) song.year else -song.year
                    }
            ).map { it.first }
        }

        phaseTargets.forEachIndexed { index, (phase, targetEnergy) ->
            val blockSongs = mutableListOf<Song>()
            val phaseLimitMs = (durationLimitMs * phaseShares[index]).toLong()
            var phaseDurationMs = 0L
            while (phaseDurationMs < phaseLimitMs && accumulatedMs < durationLimitMs) {
                val next = ordered(targetEnergy).firstOrNull { song ->
                    if (song.id !in remainingIds) return@firstOrNull false
                    val fatigueSafe = (!rules.avoidSameArtist || lastArtist == -1L ||
                        song.artistId != lastArtist) &&
                        (!rules.avoidSameAlbum || lastAlbum == -1L || song.albumId != lastAlbum)
                    if (!fatigueSafe) skippedByRule += song.id
                    fatigueSafe && song.duration <= durationLimitMs - accumulatedMs
                } ?: break
                remaining.remove(next)
                remainingIds.remove(next.id)
                blockSongs += next
                phaseDurationMs += next.duration
                accumulatedMs += next.duration
                lastArtist = next.artistId
                lastAlbum = next.albumId
            }
            if (blockSongs.isNotEmpty()) blocks += MixBlock(phase, blockSongs)
        }

        if (accumulatedMs < durationLimitMs && remaining.isNotEmpty()) {
            val extraSongs = mutableListOf<Song>()
            while (accumulatedMs < durationLimitMs) {
                val next = ordered(rules.targetEnergy).firstOrNull { song ->
                    if (song.id !in remainingIds) return@firstOrNull false
                    val fatigueSafe = (!rules.avoidSameArtist || lastArtist == -1L ||
                        song.artistId != lastArtist) &&
                        (!rules.avoidSameAlbum || lastAlbum == -1L || song.albumId != lastAlbum)
                    if (!fatigueSafe) skippedByRule += song.id
                    fatigueSafe && song.duration <= durationLimitMs - accumulatedMs
                } ?: break
                remaining.remove(next)
                remainingIds.remove(next.id)
                extraSongs += next
                accumulatedMs += next.duration
                lastArtist = next.artistId
                lastAlbum = next.albumId
            }
            if (extraSongs.isNotEmpty()) {
                val mainBlockIndex = blocks.indexOfFirst { it.phase == MixPhase.MAIN_SET }
                if (mainBlockIndex >= 0) {
                    blocks[mainBlockIndex] = blocks[mainBlockIndex].copy(
                        songs = blocks[mainBlockIndex].songs + extraSongs
                    )
                } else {
                    blocks += MixBlock(MixPhase.MAIN_SET, extraSongs)
                }
            }
        }

        val picked = blocks.flatMap { it.songs }
        val title = sessionTitle(rules, picked.size)
        return MixResult(
            picked,
            title,
            (accumulatedMs / 60_000L).toInt(),
            skippedByRule.count { skippedSongId ->
                picked.none { it.id == skippedSongId }
            },
            blocks
        )
    }

    private fun variationScore(seed: Long, songId: Long): Float {
        if (seed == 0L) return 0f
        var value = seed xor (songId * 0x9E3779B97F4A7C15uL.toLong())
        value = value xor (value ushr 30)
        value *= 0xBF58476D1CE4E5B9uL.toLong()
        value = value xor (value ushr 27)
        value *= 0x94D049BB133111EBuL.toLong()
        value = value xor (value ushr 31)
        val unit = (value ushr 11).toDouble() / (1L shl 53).toDouble()
        return (unit * 0.08 - 0.04).toFloat()
    }

    /** Distancia al objetivo de energía (para ordenar con `compareBy` decreciente). */
    private fun Song.energyScore(target: Float, features: MixAudioFeatures?): Float {
        if (features != null && features.energy > 0f) {
            return 1f - kotlin.math.abs(features.energy - target)
        }
        val rough = when {
            title.contains("remix", true) || title.contains("edit", true) -> 0.85f
            title.contains("acoustic", true) || title.contains("unplugged", true) -> 0.25f
            title.contains("live", true) -> 0.7f
            else -> 0.5f
        }
        return 1f - kotlin.math.abs(rough - target)
    }

    /**
     * Mix preferences rank known matches without excluding tracks whose tags are missing.
     * Unknown attributes contribute the neutral midpoint, so incomplete libraries still mix.
     */
    internal fun Song.mixScore(
        rules: MixRules,
        targetEnergy: Float,
        features: MixAudioFeatures?
    ): Float {
        val requestedSignals = mutableListOf<Float>()

        if (rules.targetMood != Mood.UNKNOWN) {
            val detected = features?.mood
                ?.uppercase()
                ?.let { runCatching { Mood.valueOf(it) }.getOrNull() }
                ?.takeIf { it != Mood.UNKNOWN }
                ?: analyzeLyrics("$title $albumName").mood.takeIf { it != Mood.UNKNOWN }
            requestedSignals += when {
                detected == null -> 0.5f
                detected == rules.targetMood -> 1f
                else -> 0f
            }
        }
        if (rules.targetGenre.isNotBlank()) {
            val genre = features?.genre?.takeIf(String::isNotBlank)
            requestedSignals += when {
                genre == null -> 0.5f
                genre.contains(rules.targetGenre, ignoreCase = true) -> 1f
                else -> 0f
            }
        }
        val candidateYear = features?.year?.takeIf { it > 0 } ?: year
        if (rules.targetDecade != null) {
            requestedSignals += when {
                candidateYear <= 0 -> 0.5f
                candidateYear / 10 * 10 == rules.targetDecade -> 1f
                else -> 0f
            }
        }
        if (rules.minBpm != null || rules.maxBpm != null) {
            val bpm = features?.bpm?.takeIf { it > 0 }
            requestedSignals += when {
                bpm == null -> 0.5f
                (rules.minBpm == null || bpm >= rules.minBpm) &&
                    (rules.maxBpm == null || bpm <= rules.maxBpm) -> 1f
                else -> 0f
            }
        }
        if (rules.targetLanguage.isNotBlank()) {
            val lang = features?.language?.takeIf(String::isNotBlank)
            requestedSignals += when {
                lang == null -> 0.5f
                lang.matchesLanguage(rules.targetLanguage) -> 1f
                else -> 0f
            }
        }

        val preferenceScore = if (requestedSignals.isEmpty()) {
            0.5f
        } else {
            requestedSignals.average().toFloat()
        }
        val preferenceWeight = if (
            rules.targetMood != Mood.UNKNOWN || rules.targetGenre.isNotBlank() ||
            rules.targetDecade != null || rules.minBpm != null || rules.maxBpm != null ||
            rules.targetLanguage.isNotBlank()
        ) 0.4f else 0f
        val energyWeight = 1f - preferenceWeight
        return energyScore(targetEnergy, features) * energyWeight +
            preferenceScore * preferenceWeight
    }

    /** Coincidencia de idioma: igualdad completa (ignoreCase) o prefijo de 2 letras igual. */
    private fun String.matchesLanguage(other: String): Boolean =
        equals(other, ignoreCase = true) ||
            (length >= 2 && other.length >= 2 &&
                substring(0, 2).equals(other.substring(0, 2), ignoreCase = true))

    /** Título de sesión por plantillas (Plan C: sin LLM). */
    fun sessionTitle(rules: MixRules, songCount: Int): String {
        val moodPart = when (rules.targetMood) {
            Mood.ENERGETIC -> "Sube la energía"
            Mood.CALM -> "Baja el ritmo"
            Mood.SAD -> "Madrugada"
            Mood.HAPPY -> "Buena vibra"
            Mood.ROMANTIC -> "Romántico"
            Mood.AGGRESSIVE -> "Modo intenso"
            Mood.UNKNOWN -> "Mix del día"
        }
        val timePart = when {
            rules.deepCuts -> " · Deep cuts"
            rules.throwbacks -> " · Throwbacks"
            else -> ""
        }
        return "$moodPart$timePart · ${rules.maxMinutes} min · $songCount canciones"
    }

    /** Controles de sesión que se expresan como reglas; el salto de bloque lo ejecuta la UI. */
    fun applyLiveCommand(rules: MixRules, command: String): MixRules = when (command.lowercase().trim()) {
        "más energía", "mas energia", "more energy" -> rules.copy(targetEnergy = (rules.targetEnergy + 0.2f).coerceAtMost(1f))
        "baja el ritmo", "calm down" -> rules.copy(targetEnergy = (rules.targetEnergy - 0.2f).coerceAtLeast(0f))
        // Determinista (sin random): pasa al siguiente mood del ciclo, nunca repite el actual.
        "cambia de vibra", "change vibe" -> {
            val cycle = Mood.values().filter { it != Mood.UNKNOWN }
            val nextIndex = (cycle.indexOf(rules.targetMood) + 1).mod(cycle.size)
            rules.copy(targetMood = cycle[nextIndex])
        }
        else -> rules
    }

    fun recognizeLiveCommand(command: String): String? {
        val normalized = command.lowercase().trim()
        return when {
            listOf("más energía", "mas energia", "more energy").any(normalized::contains) -> "más energía"
            listOf("baja el ritmo", "calm down", "más tranquilo").any(normalized::contains) -> "baja el ritmo"
            listOf("cambia de vibra", "change vibe").any(normalized::contains) -> "cambia de vibra"
            listOf("siguiente bloque", "next block").any(normalized::contains) -> "siguiente bloque"
            else -> null
        }
    }

    /**
     * DJ-A3: conserva las transiciones naturales de álbumes Live, DJ set y obras conceptuales.
     * Es una heurística local; no modifica ni elimina contenido.
     */
    fun shouldCrossfade(current: Song, next: Song): Boolean {
        if (current.albumId != next.albumId || current.albumId == -1L) {
            return true
        }
        val albumText = "${current.albumName} ${current.title}".lowercase()
        val nextText = "${next.albumName} ${next.title}".lowercase()
        val continuousMarkers = listOf(
            " live ", " en vivo ", "directo", "dj set", "dj mix",
            "continuous mix", "mixed", "megamix", "concept", "conceptual",
            " full album ", "álbum completo", "album completo"
        )
        val continuousText = " $albumText $nextText "
        return continuousMarkers.none { marker -> continuousText.contains(marker) }
    }
}
