package code.name.monkey.retromusic.youtube

/**
 * Resultado de una búsqueda de canciones en YouTube.
 *
 * [videoId] se usa para construir la URL `https://www.youtube.com/watch?v=<videoId>`
 * que se le pasa al downloader (yt-dlp o extractor fallback).
 */
data class YouTubeSearchResult(
    val videoId: String,
    val title: String,
    val artist: String,        // canal o artista detectado
    val durationMs: Long,      // duración en milisegundos
    val thumbnailUrl: String?, // URL de miniatura (opcional)
    val viewCount: Long?       // número de vistas (opcional)
)

/**
 * Proveedor de búsqueda de YouTube.
 *
 * Implementaciones:
 * - [NewPipeSearchProvider] (recomendada, GPLv3, vía JitPack)
 * - [StubSearchProvider] (para pruebas sin red)
 */
interface YouTubeSearchProvider {

    /**
     * Busca canciones en YouTube.
     *
     * @param query texto de búsqueda (ej. "Queen Bohemian Rhapsody")
     * @param maxResults tope de resultados (default 20)
     * @return lista de resultados, vacía si no hay coincidencias o error
     */
    suspend fun search(query: String, maxResults: Int): List<YouTubeSearchResult>
}

/** Implementación stub que devuelve resultados de ejemplo. Para pruebas y desarrollo. */
object StubSearchProvider : YouTubeSearchProvider {
    override suspend fun search(query: String, maxResults: Int): List<YouTubeSearchResult> {
        return listOf(
            YouTubeSearchResult(
                videoId = "dQw4w9WgXcQ",
                title = "Ejemplo: $query",
                artist = "Artista de ejemplo",
                durationMs = 212000,
                thumbnailUrl = null,
                viewCount = null
            )
        )
    }
}

/** Implementación real con NewPipe Extractor (dependencia GPLv3 vía JitPack — TODO: agregar). */
class NewPipeSearchProvider : YouTubeSearchProvider {
    override suspend fun search(query: String, maxResults: Int): List<YouTubeSearchResult> {
        // TODO: integrar NewPipe Extractor (com.github.teamnewpipe:NewPipeExtractor:v0.27.1) vía JitPack
        // Licencia GPLv3 — revisar compatibilidad con el resto del proyecto.
        return StubSearchProvider.search(query, maxResults)
    }
}

/** Resultado de una descarga de YouTube. */
data class YouTubeDownloadResult(
    val success: Boolean,
    val outputFile: java.io.File?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val errorMessage: String?,
    val durationMs: Long = 0
)
