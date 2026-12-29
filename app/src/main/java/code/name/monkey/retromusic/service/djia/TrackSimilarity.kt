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

/**
 * Similitud offline entre pistas (Plan C, DJ-B3): scoring ponderado, 100% determinista.
 *
 * Cada atributo aporta una señal en 0f..1f donde 0.5f significa "dato ausente/neutral":
 * nunca excluye candidatas por falta de metadata. El resultado es el promedio de las
 * senales mas un pequeno bonus si comparten artista y/o album, acotado a [0f, 1f].
 * Nunca produce NaN y no usa generadores aleatorios.
 */
object TrackSimilarity {

    private const val ABSENT = -1
    private const val ABSENT_FLOAT = -1f

    private const val BPM_WINDOW = 30   // +-30 BPM: senal 0 en los bordes
    private const val YEAR_WINDOW = 15  // +-15 anos: senal 0 en los bordes
    private const val SAME_ARTIST_BONUS = 0.10f
    private const val SAME_ALBUM_BONUS = 0.05f

    /** Perfil ligero de una pista para comparar sin tocar Room ni la UI. */
    data class Profile(
        val bpm: Int = -1,
        val energy: Float = -1f,
        val mood: String = "",
        val genre: String = "",
        val year: Int = -1,
        val artistId: Long = -1L,
        val albumId: Long = -1L
    )

    /**
     * Similitud entre [seed] y [candidate] en 0f..1f.
     *
     * Reglas por atributo:
     * - [bpm]: ausente -> 0.5f; igual -> 1f; diferencia >= ventana -> 0f; intermedio lineal.
     * - [energy]: ausente -> 0.5f; 1f - |delta| (energia en 0..1).
     * - [mood]: ausente -> 0.5f; igual (ignoreCase) -> 1f; distinto -> 0f.
     * - [genre]: ausente -> 0.5f; primer token contenido (ignoreCase) en el otro -> 1f; distinto -> 0f.
     * - [year]: ausente -> 0.5f; igual -> 1f; diferencia >= ventana -> 0f; intermedio lineal.
     *
     * Bonus: mismo artista -> +0.10, mismo album -> +0.05 (acotado a 1f).
     * Los campos ausentes aportan 0.5f (neutral) y nunca excluyen.
     */
    fun similarity(seed: Profile, candidate: Profile): Float {
        val signals = mutableListOf<Float>()
        signals += bpmSignal(seed.bpm, candidate.bpm)
        signals += energySignal(seed.energy, candidate.energy)
        signals += moodSignal(seed.mood, candidate.mood)
        signals += genreSignal(seed.genre, candidate.genre)
        signals += yearSignal(seed.year, candidate.year)

        // Siempre 5 elementos: division por cero imposible, resultado siempre finito.
        var result = signals.average().toFloat()
        if (seed.artistId > 0 && candidate.artistId > 0 && seed.artistId == candidate.artistId) {
            result = (result + SAME_ARTIST_BONUS).coerceAtMost(1f)
        }
        if (seed.albumId > 0 && candidate.albumId > 0 && seed.albumId == candidate.albumId) {
            result = (result + SAME_ALBUM_BONUS).coerceAtMost(1f)
        }
        return result.coerceIn(0f, 1f)
    }

    private fun bpmSignal(a: Int, b: Int): Float =
        if (a == ABSENT || b == ABSENT) 0.5f else (1f - kotlin.math.abs(a.toFloat() - b.toFloat()) / BPM_WINDOW).coerceIn(0f, 1f)

    private fun energySignal(a: Float, b: Float): Float {
        if (a == ABSENT_FLOAT || b == ABSENT_FLOAT || !a.isFinite() || !b.isFinite()) return 0.5f
        return (1f - kotlin.math.abs(a - b)).coerceIn(0f, 1f)
    }

    private fun moodSignal(a: String, b: String): Float =
        if (a.isBlank() || b.isBlank()) 0.5f else if (a.equals(b, ignoreCase = true)) 1f else 0f

    private fun genreSignal(a: String, b: String): Float {
        if (a.isBlank() || b.isBlank()) return 0.5f
        val firstA = firstToken(a)
        val firstB = firstToken(b)
        return if ((firstA.isNotEmpty() && b.lowercase().contains(firstA)) ||
            (firstB.isNotEmpty() && a.lowercase().contains(firstB))) 1f else 0f
    }

    private fun firstToken(genre: String): String =
        genre.trim().split(Regex("\\s+"), limit = 2).firstOrNull() ?: ""

    private fun yearSignal(a: Int, b: Int): Float =
        if (a == ABSENT || b == ABSENT) 0.5f else (1f - kotlin.math.abs(a.toFloat() - b.toFloat()) / YEAR_WINDOW).coerceIn(0f, 1f)

    /**
     * Devuelve los items de [candidates] ordenados por similitud descendente respecto a [seed].
     * Los empates se resuelven por orden original (estable y determinista).
     * [limit] <= 0 devuelve lista vacia; [limit] mayor que la cantidad devuelve todos.
     */
    fun <T> rankSimilar(
        seed: Profile,
        candidates: List<Pair<Profile, T>>,
        limit: Int,
        embeddingWeight: Float = 0f
    ): List<T> {
        if (limit <= 0 || candidates.isEmpty()) return emptyList()
        val seedEmbedding = if (embeddingWeight > 0f) TrackEmbedding.from(seed) else null
        return candidates
            .mapIndexed { index, (profile, item) ->
                val base = similarity(seed, profile)
                val score = if (seedEmbedding == null) base else {
                    (base + embeddingWeight * TrackEmbedding.cosine(
                        seedEmbedding,
                        TrackEmbedding.from(profile)
                    )).coerceIn(0f, 1f)
                }
                Triple(score, index, item)
            }
            .sortedWith(compareByDescending<Triple<Float, Int, T>>({ it.first }).thenBy({ it.second }))
            .take(limit)
            .map { it.third }
    }
}
