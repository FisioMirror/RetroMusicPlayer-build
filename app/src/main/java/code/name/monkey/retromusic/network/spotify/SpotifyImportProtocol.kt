/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.spotify

/** Una pista local de la biblioteca candidata para coincidir con un track remoto. */
data class SpotifyLibraryCandidate(
    val index: Int,
    val title: String,
    val artist: String,
    val album: String = ""
)

data class SpotifyImportMatch(
    val remote: SpotifyRemoteTrack,
    val localIndex: Int,
    val local: SpotifyLibraryCandidate,
    val score: Float
)

data class SpotifyImportMapping(
    val matches: List<SpotifyImportMatch>,
    val unmatchedRemote: List<SpotifyRemoteTrack>
) {
    val matchedLocalIndices: List<Int>
        get() = matches.map { it.localIndex }.distinct()
}

/**
 * Protocolo puro de importación Spotify → biblioteca local (dirección inversa del Plan A).
 *
 * Reutiliza [SpotifyPlaylistProtocol.score] con los roles invertidos: el track remoto actúa
 * como referencia y cada candidato local como posible coincidencia. Nunca coincide por debajo
 * de [SpotifyPlaylistProtocol.MIN_MATCH_SCORE]; cada pista local se usa a lo sumo una vez
 * (first-best determinista por score desc y luego por índice local).
 */
object SpotifyImportProtocol {

    fun matchRemoteToLibrary(
        remoteTracks: List<SpotifyRemoteTrack>,
        library: List<SpotifyLibraryCandidate>,
        minScore: Float = SpotifyPlaylistProtocol.MIN_MATCH_SCORE
    ): SpotifyImportMapping {
        val matches = mutableListOf<SpotifyImportMatch>()
        val usedLocal = mutableSetOf<Int>()
        val unmatchedRemote = mutableListOf<SpotifyRemoteTrack>()

        // Procesar en orden remoto; para cada remoto elegir el mejor local libre.
        remoteTracks.forEach { remote ->
            val remoteRef = SpotifyLocalTrack(remote.title, remote.artist, remote.album)
            val best = library.asSequence()
                .filter { it.index !in usedLocal }
                .map { candidate ->
                    val candidateRef = SpotifyRemoteTrack(
                        id = "local:${candidate.index}",
                        uri = "",
                        title = candidate.title,
                        artist = candidate.artist,
                        album = candidate.album
                    )
                    val score = SpotifyPlaylistProtocol.score(remoteRef, candidateRef)
                    Triple(candidate, score, candidate.index)
                }
                .filter { it.second >= minScore }
                .sortedWith(
                    compareByDescending<Triple<SpotifyLibraryCandidate, Float, Int>> { it.second }
                        .thenBy { it.third }
                )
                .firstOrNull()

            if (best != null) {
                usedLocal += best.third
                matches += SpotifyImportMatch(
                    remote = remote,
                    localIndex = best.third,
                    local = best.first,
                    score = best.second
                )
            } else {
                unmatchedRemote += remote
            }
        }
        return SpotifyImportMapping(matches, unmatchedRemote)
    }
}
