package code.name.monkey.retromusic.youtube

import code.name.monkey.retromusic.service.staging.PlaylistDraftParser
import java.util.Locale

data class YouTubeBatchItem(
    val videoId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val query: String? = null
)

data class YouTubeBatchParseResult(
    val items: List<YouTubeBatchItem>,
    val errors: List<String>
)

object YouTubeBatchParser {
    private val plainVideoId = Regex("^[A-Za-z0-9_-]{6,64}$")

    fun parse(text: String): YouTubeBatchParseResult {
        val items = mutableListOf<YouTubeBatchItem>()
        val errors = mutableListOf<String>()
        val seenVideos = mutableSetOf<String>()
        val seenQueries = mutableSetOf<String>()
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val videoId = YouTubeInputParser.extractVideoId(line)
                ?: line.takeIf { plainVideoId.matches(it) }
            val playlistId = YouTubeInputParser.extractPlaylistId(line)
            when {
                videoId != null -> {
                    if (seenVideos.add(videoId)) {
                        items += YouTubeBatchItem(videoId = videoId)
                    }
                }
                playlistId != null -> {
                    errors += "Línea ${index + 1}: pegá la playlist completa en el campo principal"
                }
                YouTubeInputParser.looksLikeUrl(line) || line.contains("://") -> {
                    errors += "Línea ${index + 1}: no se reconoció un video de YouTube"
                }
                else -> {
                    val track = runCatching {
                        PlaylistDraftParser.parse(line).tracks.firstOrNull()
                    }.getOrNull()
                    val query = track?.let {
                        listOf(it.artist, it.title)
                            .filter(String::isNotBlank)
                            .joinToString(" ")
                            .takeIf(String::isNotBlank)
                    }
                    if (query == null) {
                        errors += "Línea ${index + 1}: no se reconoció una canción"
                    } else if (seenQueries.add(query.lowercase(Locale.ROOT))) {
                        items += YouTubeBatchItem(
                            title = track.title,
                            artist = track.artist,
                            query = query
                        )
                    }
                }
            }
        }
        return YouTubeBatchParseResult(items = items, errors = errors)
    }
}
