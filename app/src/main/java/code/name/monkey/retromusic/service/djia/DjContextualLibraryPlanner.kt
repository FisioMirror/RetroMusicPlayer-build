package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import java.text.Normalizer

object DjContextualLibraryPlanner {
    data class Features(val genre: String = "", val mood: String = "")
    data class Result(
        val songs: List<Song>,
        val matchedArtists: List<String>,
        val unmatchedArtists: List<String>
    )

    fun select(
        command: DjContextualCommand,
        songs: List<Song>,
        featuresBySongId: Map<Long, Features>
    ): Result = when (command) {
        is DjContextualCommand.PlayArtists -> fromArtists(command.artists, command.limit, songs)
        is DjContextualCommand.CreatePlaylist -> {
            val artistResult = if (command.artists.isEmpty()) {
                Result(emptyList(), emptyList(), emptyList())
            } else {
                fromArtists(command.artists, command.limit, songs)
            }
            val tasteSongs = selectByTaste(command, songs, featuresBySongId)
            val combined = roundRobin(listOf(artistResult.songs, tasteSongs)).take(command.limit)
            Result(combined, artistResult.matchedArtists, artistResult.unmatchedArtists)
        }
    }

    private fun fromArtists(artists: List<String>, limit: Int, songs: List<Song>): Result {
        val groups = artists.map { artist ->
            val normalized = normalize(artist)
            val exact = songs.filter { normalize(it.artistName) == normalized }
            val partial = if (exact.isEmpty()) {
                songs.filter { normalize(it.artistName).contains(normalized) || normalized.contains(normalize(it.artistName)) }
            } else {
                exact
            }
            artist to partial.distinctBy { it.id }
        }
        val unmatched = groups.filter { it.second.isEmpty() }.map { it.first }
        val selected = roundRobin(groups.map { it.second }).take(limit.coerceIn(1, 100))
        return Result(selected, groups.filter { it.second.isNotEmpty() }.map { it.first }, unmatched)
    }

    private fun selectByTaste(
        command: DjContextualCommand.CreatePlaylist,
        songs: List<Song>,
        featuresBySongId: Map<Long, Features>
    ): List<Song> {
        if (command.genres.isEmpty() && command.moods.isEmpty()) return emptyList()
        val requestedGenres = command.genres.map(::normalize).toSet()
        val requestedMoods = command.moods.flatMap { moodKeywords(it) }.map(::normalize).toSet()
        return songs.filter { song ->
            val features = featuresBySongId[song.id] ?: return@filter false
            val genre = normalize(features.genre)
            val mood = normalize(features.mood)
            (requestedGenres.isNotEmpty() && requestedGenres.any { genre.contains(it) || it.contains(genre) && genre.isNotBlank() }) ||
                (requestedMoods.isNotEmpty() && requestedMoods.any { mood.contains(it) || it.contains(mood) && mood.isNotBlank() })
        }.distinctBy { it.id }
    }

    private fun moodKeywords(mood: String): List<String> = when (mood) {
        "calm" -> listOf("calm", "relajad", "tranquil", "chill")
        "energetic" -> listOf("energet", "intenso", "intensa", "fuerte")
        "party" -> listOf("party", "fiesta", "festiv", "baile")
        "study" -> listOf("study", "estudio", "concentracion")
        "happy" -> listOf("happy", "feliz", "alegre")
        "sad" -> listOf("sad", "triste")
        else -> listOf(mood)
    }

    private fun roundRobin(groups: List<List<Song>>): List<Song> {
        val queues = groups.filter { it.isNotEmpty() }.map { it.toMutableList() }
        val result = mutableListOf<Song>()
        val seen = mutableSetOf<Long>()
        while (queues.any { it.isNotEmpty() }) {
            queues.forEach { queue ->
                if (queue.isNotEmpty()) {
                    val song = queue.removeAt(0)
                    if (seen.add(song.id)) result.add(song)
                }
            }
        }
        return result
    }

    private fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
