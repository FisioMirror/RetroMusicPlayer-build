/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import java.text.Normalizer
import java.util.Locale

/**
 * Protocolo puro de matching/planificación compartido por los conectores externos.
 *
 * No hace red ni conoce tokens. El matcher normaliza tildes/mayúsculas/puntuación y exige un
 * umbral mínimo para no agregar pistas equivocadas; los planes son deterministas y sirven
 * tanto de dry-run como de contrato de ejecución.
 */
object PlaylistTransferProtocol {
    const val MIN_MATCH_SCORE = 0.72f
    const val DEEZER_CHUNK = 50
    const val TIDAL_CHUNK = 50
    const val YOUTUBE_MAX_RESULTS = 5

    fun chunk(items: List<String>, size: Int): List<List<String>> {
        require(size > 0) { "El tamaño de lote debe ser positivo" }
        if (items.isEmpty()) return emptyList()
        return items.chunked(size)
    }

    fun bestMatch(
        local: ConnectorLocalTrack,
        localIndex: Int,
        candidates: List<ConnectorRemoteTrack>,
        minScore: Float = MIN_MATCH_SCORE
    ): ConnectorTrackMatch? {
        val scored = candidates.mapNotNull { candidate ->
            val score = score(local, candidate)
            if (score > 0f) Triple(candidate, score, candidate.id) else null
        }.sortedWith(
            compareByDescending<Triple<ConnectorRemoteTrack, Float, String>> { it.second }
                .thenBy { it.third }
        )
        val best = scored.firstOrNull() ?: return null
        if (best.second < minScore) return null
        val second = scored.getOrNull(1)
        if (second != null && second.second >= minScore &&
            best.second - second.second < 0.04f &&
            normalize(best.first.title + " " + best.first.artist) !=
            normalize(second.first.title + " " + second.first.artist)
        ) {
            if (exactness(local, second.first) > exactness(local, best.first)) {
                return ConnectorTrackMatch(localIndex, local, second.first, second.second)
            }
        }
        return ConnectorTrackMatch(localIndex, local, best.first, best.second)
    }

    fun matchSearches(
        localTracks: List<ConnectorLocalTrack>,
        candidatesByTrack: List<List<ConnectorRemoteTrack>>,
        minScore: Float = MIN_MATCH_SCORE
    ): ConnectorTrackMapping {
        require(localTracks.size == candidatesByTrack.size) {
            "Cada pista local necesita su lista de candidatos"
        }
        val matches = mutableListOf<ConnectorTrackMatch>()
        val unmatched = mutableListOf<ConnectorLocalTrack>()
        localTracks.forEachIndexed { index, local ->
            val match = bestMatch(local, index, candidatesByTrack[index], minScore)
            if (match != null) matches += match else unmatched += local
        }
        return ConnectorTrackMapping(matches, unmatched)
    }

    fun findPlaylistByName(
        playlists: List<ConnectorPlaylistRef>,
        name: String
    ): ConnectorPlaylistRef? {
        val target = normalize(name)
        if (target.isEmpty()) return null
        return playlists.firstOrNull { normalize(it.name) == target }
    }

    fun planCreate(
        kind: ConnectorKind,
        name: String,
        mapping: ConnectorTrackMapping,
        description: String = "",
        public: Boolean = false
    ): ConnectorPlan {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "El nombre de la playlist es obligatorio" }
        val trackIds = mapping.matchedTrackIds.distinct()
        val operations = if (trackIds.isEmpty()) emptyList() else listOf(
            ConnectorOperation.CreatePlaylist(
                name = cleanName,
                descriptionText = description.trim().take(300),
                public = public,
                trackIds = trackIds
            )
        )
        return ConnectorPlan(kind, TransferMode.CREATE_NEW, cleanName, operations, mapping)
    }

    fun planUpdate(
        kind: ConnectorKind,
        playlist: ConnectorPlaylistRef,
        mapping: ConnectorTrackMapping,
        existingItems: List<RemotePlaylistItem>
    ): ConnectorPlan {
        val desired = mapping.matchedTrackIds.distinct()
        val existingTrackIds = existingItems.map { it.trackId }
        val unchanged = desired.isNotEmpty() && desired == existingTrackIds
        val operations = if (unchanged || desired.isEmpty()) {
            emptyList()
        } else {
            listOf(
                ConnectorOperation.UpdatePlaylist(
                    playlistId = playlist.id,
                    playlistName = playlist.name,
                    itemsToRemove = existingItems,
                    trackIdsToAdd = desired
                )
            )
        }
        return ConnectorPlan(
            kind = kind,
            mode = TransferMode.UPDATE_EXISTING,
            targetName = playlist.name,
            operations = operations,
            mapping = mapping,
            existingPlaylistId = playlist.id
        )
    }

    fun score(local: ConnectorLocalTrack, remote: ConnectorRemoteTrack): Float {
        val titleScore = textSimilarity(local.title, remote.title)
        val artistScore = textSimilarity(local.artist, remote.artist, allowContainment = true)
        if (titleScore == 0f) return 0f
        return (titleScore * 0.65f + artistScore * 0.35f).coerceIn(0f, 1f)
    }

    private fun exactness(local: ConnectorLocalTrack, remote: ConnectorRemoteTrack): Int {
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
