/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import java.net.URI

/** Entrada del usuario en el buscador/descargador de YouTube (N2: enlace o búsqueda). */
sealed class YouTubeInput {
    /** Texto libre para buscar en YouTube. */
    data class Query(val query: String) : YouTubeInput()

    /** Enlace directo a un video de YouTube (watch, youtu.be, shorts, embed, live). */
    data class Video(val videoId: String) : YouTubeInput()

    /** Enlace a una playlist completa de YouTube. */
    data class Playlist(val playlistId: String) : YouTubeInput()

    /** Parece una URL pero no es un enlace de YouTube con video. */
    data class InvalidUrl(val raw: String) : YouTubeInput()
}

/**
 * Parser puro de entradas para YouTube (testeable en JVM, sin Android):
 * - Enlaces `youtube.com/watch?v=ID`, `youtu.be/ID`, `/shorts/ID`, `/embed/ID`, `/live/ID`,
 *   `music.youtube.com/watch?v=ID` y `m.youtube.com/watch?v=ID` (con o sin `https://`).
 * - Cualquier otro texto se trata como búsqueda.
 * - URLs de otros dominios o de YouTube sin video se rechazan como [YouTubeInput.InvalidUrl].
 */
object YouTubeInputParser {

    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{6,64}$")
    private val PLAYLIST_ID = Regex("^[A-Za-z0-9_-]{2,128}$")

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "youtube-nocookie.com"
    )

    private val URL_HOSTS = listOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com"
    )

    /** URL embebida en texto compartido (ej. "Título del video https://youtu.be/ID"). */
    private val URL_IN_TEXT = Regex("https?://\\S+")

    /** Clasifica el texto escrito por el usuario. */
    fun parse(raw: String): YouTubeInput {
        val text = raw.trim()
        if (text.isEmpty()) return YouTubeInput.InvalidUrl(text)
        val videoId = extractVideoId(text)
        if (videoId != null) return YouTubeInput.Video(videoId)
        val playlistId = extractPlaylistId(text)
        if (playlistId != null) return YouTubeInput.Playlist(playlistId)
        val embedded = URL_IN_TEXT.find(text)?.value?.trimEnd('.', ',', ')', ']', '}', '"', '\'')
        if (embedded != null) {
            val embeddedVideoId = extractVideoId(embedded)
            if (embeddedVideoId != null) return YouTubeInput.Video(embeddedVideoId)
            val embeddedPlaylistId = extractPlaylistId(embedded)
            return if (embeddedPlaylistId != null) {
                YouTubeInput.Playlist(embeddedPlaylistId)
            } else {
                YouTubeInput.InvalidUrl(embedded)
            }
        }
        if (looksLikeUrl(text)) return YouTubeInput.InvalidUrl(text)
        return YouTubeInput.Query(text)
    }

    /** true si el texto parece una URL (esquema o dominio, aunque no sea de YouTube). */
    fun looksLikeUrl(raw: String): Boolean {
        val text = raw.trim()
        if (text.isEmpty()) return false
        if (text.contains("://")) return true
        val lower = text.lowercase()
        return URL_HOSTS.any { host ->
            lower == host || lower.startsWith("$host/") || lower.startsWith("$host?")
        }
    }

    /** Extrae el videoId de un enlace de YouTube, o null si no es un video de YouTube. */
    fun extractVideoId(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val normalized = if (text.contains("://")) text else "https://$text"
        val uri = try {
            URI(normalized)
        } catch (_: Exception) {
            return null
        }
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        if (host !in YOUTUBE_HOSTS) return null
        val path = uri.path.orEmpty()
        val query = parseQuery(uri.query)
        return when {
            host == "youtu.be" -> validId(path.trim('/').substringBefore('/'))
            path == "/watch" || path == "/watch/" -> validId(query["v"])
            path.startsWith("/shorts/") -> validId(path.removePrefix("/shorts/").substringBefore('/'))
            path.startsWith("/embed/") -> validId(path.removePrefix("/embed/").substringBefore('/'))
            path.startsWith("/live/") -> validId(path.removePrefix("/live/").substringBefore('/'))
            path.startsWith("/v/") -> validId(path.removePrefix("/v/").substringBefore('/'))
            else -> null
        }
    }

    /** Extrae el identificador de una playlist de YouTube, o null si no corresponde. */
    fun extractPlaylistId(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val normalized = if (text.contains("://")) text else "https://$text"
        val uri = try {
            URI(normalized)
        } catch (_: Exception) {
            return null
        }
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        if (host !in YOUTUBE_HOSTS) return null
        return validPlaylistId(parseQuery(uri.query)["list"])
    }

    /** URL canónica para resolver una playlist completa. */
    fun playlistUrl(playlistId: String): String = "https://www.youtube.com/playlist?list=$playlistId"

    /** URL canónica para pedir la info/descarga de un video. */
    fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    private fun validId(candidate: String?): String? {
        val id = candidate?.trim().orEmpty()
        return id.takeIf { VIDEO_ID.matches(it) }
    }

    private fun validPlaylistId(candidate: String?): String? {
        val id = candidate?.trim().orEmpty()
        return id.takeIf { PLAYLIST_ID.matches(it) }
    }

    private fun parseQuery(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (part in query.split('&')) {
            val index = part.indexOf('=')
            if (index <= 0) continue
            val key = part.substring(0, index)
            val value = part.substring(index + 1)
            result.putIfAbsent(key, value)
        }
        return result
    }
}
