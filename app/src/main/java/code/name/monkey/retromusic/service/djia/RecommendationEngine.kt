/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

// TasteWeight vive en este mismo package (service.djia, TasteProfile.kt): no requiere import.

/**
 * DJ-B3 — Motor de recomendaciones dedicadas, 100% local y determinista.
 *
 * Puntúa candidatas con [TrackSimilarity.similarity], aplica filtros de anti-fatiga y
 * devuelve un [reason] legible por candidato. Nunca usa generadores aleatorios, nunca lee
 * red ni Android, y nunca produce NaN. Todas las entradas son inyectadas, por lo que el
 * mismo input siempre devuelve el mismo output (incluido el motivo).
 */
object RecommendationEngine {

    /** Motivo cuando la candidata comparte artista con la semilla. */
    private const val REASON_SAME_ARTIST = "Del mismo artista"
    /** Motivo cuando comparten el primer token del género (ignoreCase, no blank). */
    private const val REASON_SAME_GENRE = "De tu género"
    /** Motivo cuando comparten el ánimo (mood, ignoreCase, no blank). */
    private const val REASON_SAME_MOOD = "Mismo ánimo"
    /** Motivo por defecto cuando no hay señal clara. */
    private const val REASON_DEFAULT = "Parecida"

    /** Candidata a recomendar: id de canción + su perfil de similitud. */
    data class RecCandidate(val songId: Long, val profile: TrackSimilarity.Profile)

    /** Resultado de una recomendación: id, puntuación 0f..1f y motivo determinista. */
    data class Recommendation(val songId: Long, val score: Float, val reason: String)

    /** Opciones de filtrado y acotado para [recommend]. */
    data class RecOptions(
        val excludeSongIds: Set<Long> = emptySet(),
        val recentlyPlayedSongIds: Set<Long> = emptySet(),
        val recentlyPlayedArtistIds: Set<Long> = emptySet(),
        val avoidRecentlyPlayed: Boolean = true,
        val avoidSameArtistAsSeed: Boolean = false,
        val seedArtistId: Long = -1L,
        val artistFatigue: Boolean = false,
        val limit: Int = 25
    )

    /**
     * Devuelve las [candidates] más parecidas a [seed], filtradas y ordenadas.
     *
     * Filtros (en orden):
     *  1. se descarta cualquier canción en [RecOptions.excludeSongIds];
     *  2. si [RecOptions.avoidRecentlyPlayed], se descarta cualquier canción en
     *     [RecOptions.recentlyPlayedSongIds];
     *  3. si [RecOptions.avoidSameArtistAsSeed] y [RecOptions.seedArtistId] > 0, se descarta
     *     cualquier candidata cuyo [TrackSimilarity.Profile.artistId] coincida con la semilla.
     *
     * Puntuación: [TrackSimilarity.similarity(seed, candidate.profile)].
     *
     * Orden determinista: puntuación descendente, luego [songId] ascendente (empate estable
     * y reproducible). [limit] <= 0 devuelve lista vacía.
     *
     * El [reason] se elige por prioridad fija:
     *  1. mismo artista (`profile.artistId == seed.artistId && seed.artistId > 0`) →
     *     "Del mismo artista"
     *  2. mismo género (primer token coincide, ignoreCase, no blank) → "De tu género"
     *  3. mismo ánimo (mood no blank, ignoreCase) → "Mismo ánimo"
     *  4. cualquier otro caso → "Parecida"
     */
    fun recommend(
        seed: TrackSimilarity.Profile,
        candidates: List<RecCandidate>,
        options: RecOptions
    ): List<Recommendation> {
        if (options.limit <= 0 || candidates.isEmpty()) {
            return emptyList()
        }

        val scored = candidates
            .filter { cand ->
                if (cand.songId in options.excludeSongIds) return@filter false
                if (options.avoidRecentlyPlayed && cand.songId in options.recentlyPlayedSongIds) {
                    return@filter false
                }
                if (
                    options.avoidSameArtistAsSeed &&
                    options.seedArtistId > 0L &&
                    cand.profile.artistId == options.seedArtistId
                ) {
                    return@filter false
                }
                true
            }
            .map { cand ->
                var score = TrackSimilarity.similarity(seed, cand.profile)
                if (options.artistFatigue && cand.profile.artistId > 0L &&
                    cand.profile.artistId in options.recentlyPlayedArtistIds
                ) {
                    score -= 0.08f
                }
                if (!score.isFinite()) {
                    score = 0.5f
                } else {
                    score = score.coerceIn(0f, 1f)
                }
                Recommendation(cand.songId, score, reasonOf(seed, cand.profile))
            }

        return scored
            .sortedWith(compareByDescending<Recommendation>({ it.score }).thenBy({ it.songId }))
            .take(options.limit)
    }

    /**
     * Motivo determinista por candidato, comparando [seed] vs [profile].
     * Prioridad: artista > género > ánimo → genérico.
     */
    private fun reasonOf(seed: TrackSimilarity.Profile, profile: TrackSimilarity.Profile): String {
        if (seed.artistId > 0L && profile.artistId == seed.artistId) {
            return REASON_SAME_ARTIST
        }
        if (sameGenre(seed.genre, profile.genre)) {
            return REASON_SAME_GENRE
        }
        if (
            seed.mood.isNotBlank() && profile.mood.isNotBlank() &&
            seed.mood.equals(profile.mood, ignoreCase = true)
        ) {
            return REASON_SAME_MOOD
        }
        return REASON_DEFAULT
    }

    /** Mismo género si el primer token de uno está contenido en el otro (ignoreCase, no blank). */
    private fun sameGenre(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        val firstA = firstToken(a)
        val firstB = firstToken(b)
        return (firstA.isNotEmpty() && b.lowercase().contains(firstA)) ||
            (firstB.isNotEmpty() && a.lowercase().contains(firstB))
    }

    private fun firstToken(genre: String): String =
        genre.trim().split(Regex("\\s+"), limit = 2).firstOrNull() ?: ""

    /**
     * Semilla "de gusto" ligera a partir del perfil de gustos.
     *
     * Usa el género top ([TasteProfile.topGenres]) como [TrackSimilarity.Profile.genre].
     * [TasteWeight] no trae id de artista, por lo tanto
     * [TrackSimilarity.Profile.artistId] queda en -1 (sin bonus de artista). Devuelve
     * `null` cuando no hay géneros, para que el llamante sepa que no hay semilla de gusto
     * usable. [topArtists] se recibe por simetría con [TasteProfile] pero no aporta un id
     * usable aquí: es un seed ligero basado principalmente en género.
     */
    fun tasteSeed(topGenres: List<TasteWeight>, topArtists: List<TasteWeight>): TrackSimilarity.Profile? {
        val genre = topGenres.firstOrNull()?.name
        if (genre.isNullOrBlank()) {
            return null
        }
        // topArtists se acepta por simetría con el perfil, pero TasteWeight no lleva id.
        return TrackSimilarity.Profile(
            bpm = -1,
            energy = -1f,
            mood = "",
            genre = genre,
            year = -1,
            artistId = -1L,
            albumId = -1L
        )
    }
}
