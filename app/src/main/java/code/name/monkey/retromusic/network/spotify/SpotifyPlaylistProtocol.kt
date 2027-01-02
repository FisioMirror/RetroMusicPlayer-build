/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.spotify

import java.text.Normalizer
import java.util.Locale
import kotlin.math.max

data class SpotifyLocalTrack(
    val title: String,
    val artist: String,
    val album: String = ""
)

data class SpotifyRemoteTrack(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String = ""
)

data class SpotifyPlaylistRef(
    val id: String,
    val name: String,
    val ownerId: String? = null,
    val trackCount: Int = 0
)

data class SpotifyTrackMatch(
    val localIndex: Int,
    val local: SpotifyLocalTrack,
    val track: SpotifyRemoteTrack,
    val score: Float
)

data class SpotifyTrackMapping(
    val matches: List<SpotifyTrackMatch>,
    val unmatched: List<SpotifyLocalTrack>
) {
    val matchedUris: List<String>
        get() = matches.map { it.track.uri }
}

enum class SpotifySyncMode {
    /** Crea una playlist nueva con el nombre indicado. */
    CREATE_NEW,

    /** Reemplaza el contenido de una playlist existente (por id o por nombre). */
    UPDATE_EXISTING
}

sealed class SpotifySyncOperation {
    abstract val description: String

    data class CreatePlaylist(
        val userId: String,
        val name: String,
        val descriptionText: String,
        val public: Boolean,
        val uris: List<String>
    ) : SpotifySyncOperation() {
        override val description: String
            get() = "Crear playlist \"$name\" (${uris.size} pistas)"
    }

    data class ReplaceItems(
        val playlistId: String,
        val uris: List<String>
    ) : SpotifySyncOperation() {
        override val description: String
            get() = "Actualizar playlist $playlistId (${uris.size} pistas)"
    }
}

/**
 * Plan de sincronización. Es el resultado del *dry-run*: describe exactamente qué se haría sin
 * ejecutar ninguna escritura. Nunca contiene tokens ni datos del baúl (el llamador solo le pasa
 * pistas públicas de la biblioteca/draft).
 */
data class SpotifySyncPlan(
    val mode: SpotifySyncMode,
    val targetName: String,
    val operations: List<SpotifySyncOperation>,
    val mapping: SpotifyTrackMapping,
    val existingPlaylistId: String? = null
) {
    val isNoOp: Boolean get() = operations.isEmpty()
    val hasWrites: Boolean get() = operations.isNotEmpty()

    fun summary(): String = buildString {
        append("Modo: ")
        append(if (mode == SpotifySyncMode.CREATE_NEW) "crear nueva" else "actualizar existente")
        append(" · Playlist: ").append(targetName)
        append(" · Coincidencias: ").append(mapping.matches.size)
        append(" · Sin coincidencia: ").append(mapping.unmatched.size)
        if (isNoOp) {
            append("\nSin cambios: la playlist ya tiene esas pistas en el mismo orden.")
        } else {
            operations.forEach { append("\n• ").append(it.description) }
        }
    }
}

/**
 * Protocolo puro de mapeo y planificación para Spotify (Plan A).
 *
 * - [bestMatch]/[matchTracks] relacionan una pista local con resultados de búsqueda remotos
 *   normalizando mayúsculas, tildes y puntuación; nunca adivinan por debajo de [MIN_MATCH_SCORE].
 * - [planCreate]/[planUpdate] generan el plan de escritura sin tocar la red.
 * - [chunkUris] respeta el máximo de 100 URIs por request de la API de Spotify.
 */
object SpotifyPlaylistProtocol {
    const val MAX_URIS_PER_REQUEST = 100
    const val MIN_MATCH_SCORE = 0.72f

    fun chunkUris(uris: List<String>): List<List<String>> {
        if (uris.isEmpty()) return emptyList()
        return uris.chunked(MAX_URIS_PER_REQUEST)
    }

    fun bestMatch(
        local: SpotifyLocalTrack,
        localIndex: Int,
        candidates: List<SpotifyRemoteTrack>,
        minScore: Float = MIN_MATCH_SCORE
    ): SpotifyTrackMatch? {
        val scored = candidates.mapNotNull { candidate ->
            val score = score(local, candidate)
            if (score > 0f) Triple(candidate, score, candidate.id) else null
        }.sortedWith(
            compareByDescending<Triple<SpotifyRemoteTrack, Float, String>> { it.second }
                .thenBy { it.third }
        )
        val best = scored.firstOrNull() ?: return null
        // Si hay dos candidatos casi empatados, preferimos no elegir al azar.
        val second = scored.getOrNull(1)
        if (second != null && best.second - second.second < 0.04f &&
            normalize(best.first.title + " " + best.first.artist) !=
            normalize(second.first.title + " " + second.first.artist)
        ) {
            // Desempate determinista por el que tenga artista idéntico/título idéntico.
            val bestExact = exactness(local, best.first)
            val secondExact = exactness(local, second.first)
            if (secondExact > bestExact) {
                if (second.second >= minScore) {
                    return SpotifyTrackMatch(localIndex, local, second.first, second.second)
                }
                return null
            }
        }
        if (best.second < minScore) return null
        return SpotifyTrackMatch(localIndex, local, best.first, best.second)
    }

    /**
     * Mapea todas las pistas locales contra un catálogo único de candidatos remotos.
     * Para búsquedas por pista usar [bestMatch] con los resultados de cada búsqueda.
     */
    fun matchTracks(
        localTracks: List<SpotifyLocalTrack>,
        catalog: List<SpotifyRemoteTrack>,
        minScore: Float = MIN_MATCH_SCORE
    ): SpotifyTrackMapping {
        val matches = mutableListOf<SpotifyTrackMatch>()
        val unmatched = mutableListOf<SpotifyLocalTrack>()
        localTracks.forEachIndexed { index, local ->
            val match = bestMatch(local, index, catalog, minScore)
            if (match != null) matches += match else unmatched += local
        }
        return SpotifyTrackMapping(matches, unmatched)
    }

    fun matchSearches(
        localTracks: List<SpotifyLocalTrack>,
        candidatesByTrack: List<List<SpotifyRemoteTrack>>,
        minScore: Float = MIN_MATCH_SCORE
    ): SpotifyTrackMapping {
        require(localTracks.size == candidatesByTrack.size) {
            "Cada pista local necesita su lista de candidatos"
        }
        val matches = mutableListOf<SpotifyTrackMatch>()
        val unmatched = mutableListOf<SpotifyLocalTrack>()
        localTracks.forEachIndexed { index, local ->
            val match = bestMatch(local, index, candidatesByTrack[index], minScore)
            if (match != null) matches += match else unmatched += local
        }
        return SpotifyTrackMapping(matches, unmatched)
    }

    fun planCreate(
        userId: String,
        name: String,
        mapping: SpotifyTrackMapping,
        description: String = "",
        public: Boolean = false
    ): SpotifySyncPlan {
        val cleanName = name.trim()
        require(userId.isNotBlank()) { "Falta el id de usuario de Spotify" }
        require(cleanName.isNotBlank()) { "El nombre de la playlist es obligatorio" }
        require(cleanName.length <= 100) { "El nombre de la playlist supera los 100 caracteres" }
        val uris = mapping.matchedUris
        val operations = if (uris.isEmpty()) {
            emptyList()
        } else {
            listOf(
                SpotifySyncOperation.CreatePlaylist(
                    userId = userId,
                    name = cleanName,
                    descriptionText = description.trim().take(300),
                    public = public,
                    uris = uris
                )
            )
        }
        return SpotifySyncPlan(
            mode = SpotifySyncMode.CREATE_NEW,
            targetName = cleanName,
            operations = operations,
            mapping = mapping
        )
    }

    fun planUpdate(
        playlist: SpotifyPlaylistRef,
        mapping: SpotifyTrackMapping,
        existingTrackUris: List<String>
    ): SpotifySyncPlan {
        require(playlist.id.isNotBlank()) { "Falta el id de la playlist de Spotify" }
        val desired = mapping.matchedUris
        val unchanged = desired.isNotEmpty() && desired == existingTrackUris
        val operations = if (unchanged || desired.isEmpty()) {
            emptyList()
        } else {
            listOf(SpotifySyncOperation.ReplaceItems(playlist.id, desired))
        }
        return SpotifySyncPlan(
            mode = SpotifySyncMode.UPDATE_EXISTING,
            targetName = playlist.name,
            operations = operations,
            mapping = mapping,
            existingPlaylistId = playlist.id
        )
    }

    fun findPlaylistByName(
        playlists: List<SpotifyPlaylistRef>,
        name: String
    ): SpotifyPlaylistRef? {
        val target = normalize(name)
        if (target.isEmpty()) return null
        return playlists.firstOrNull { normalize(it.name) == target }
    }

    fun score(local: SpotifyLocalTrack, remote: SpotifyRemoteTrack): Float {
        val titleScore = textSimilarity(local.title, remote.title)
        val artistScore = textSimilarity(local.artist, remote.artist, allowContainment = true)
        if (titleScore == 0f) return 0f
        val base = titleScore * 0.65f + artistScore * 0.35f
        // Si el artista local y el remoto se contienen mutuamente (feat., "&", etc.) el score
        // no debe caer por una cadena más larga en el lado remoto.
        return base.coerceIn(0f, 1f)
    }

    private fun exactness(local: SpotifyLocalTrack, remote: SpotifyRemoteTrack): Int {
        var points = 0
        if (normalize(local.title) == normalize(remote.title)) points += 2
        if (normalize(local.artist) == normalize(remote.artist)) points += 1
        return points
    }

    private fun textSimilarity(a: String, b: String, allowContainment: Boolean = false): Float {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0f
        if (na == nb) return 1f
        if (allowContainment && (na.contains(nb) || nb.contains(na))) return 0.86f
        if (na.contains(nb) || nb.contains(na)) {
            val shorter = minOf(na.length, nb.length)
            val longer = maxOf(na.length, nb.length)
            if (shorter >= 3 && shorter.toFloat() / longer >= 0.55f) return 0.82f
        }
        val tokensA = na.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokensB = nb.split(' ').filter { it.isNotEmpty() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f
        val intersection = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        val jaccard = intersection.toFloat() / union.toFloat()
        val bigram = diceBigrams(na, nb)
        return (jaccard * 0.6f + bigram * 0.4f).coerceIn(0f, 1f)
    }

    private fun diceBigrams(a: String, b: String): Float {
        if (a.length < 2 || b.length < 2) return 0f
        val bigramsA = (0 until a.length - 1).map { a.substring(it, it + 2) }
        val bigramsB = (0 until b.length - 1).map { b.substring(it, it + 2) }
        val counts = mutableMapOf<String, Int>()
        bigramsA.forEach { counts[it] = (counts[it] ?: 0) + 1 }
        var matches = 0
        bigramsB.forEach { bg ->
            val remaining = counts[bg] ?: 0
            if (remaining > 0) {
                matches++
                counts[bg] = remaining - 1
            }
        }
        return (2f * matches) / (bigramsA.size + bigramsB.size).toFloat()
    }

    fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
        val withoutAccents = decomposed.replace(Regex("\\p{M}+"), "")
        return withoutAccents.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }
}
