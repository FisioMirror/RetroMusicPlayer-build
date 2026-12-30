package code.name.monkey.retromusic.youtube

import android.util.Log
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.withNetworkPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response as NewPipeResponse
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeService
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeSearchExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

/**
 * Resultado de una búsqueda de canciones en YouTube.
 *
 * [videoId] se usa para construir la URL `https://www.youtube.com/watch?v=<videoId>`
 * que se le pasa al downloader (motor NewPipe del servicio).
 */
data class YouTubeSearchResult(
    val videoId: String,
    val title: String,
    val artist: String,        // canal o artista detectado
    val durationMs: Long,      // duración en milisegundos
    val thumbnailUrl: String?, // URL de miniatura (opcional)
    val viewCount: Long?       // número de vistas (opcional)
)

data class YouTubePlaylistResult(
    val title: String,
    val items: List<YouTubeSearchResult>
)

/** Error de búsqueda/extracción con mensaje para la UI (N4: errores claros). */
class YouTubeSearchException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Proveedor de búsqueda de YouTube. */
interface YouTubeSearchProvider {

    /**
     * Busca canciones en YouTube.
     *
     * @param query texto de búsqueda (ej. "Queen Bohemian Rhapsody")
     * @param maxResults tope de resultados (default 20)
     * @return lista de resultados, vacía si no hay coincidencias
     * @throws YouTubeSearchException si falló la búsqueda (red, timeout, extracción)
     */
    suspend fun search(query: String, maxResults: Int): List<YouTubeSearchResult>

    /**
     * Resuelve los metadatos de un video por su id (para enlaces directos, N2).
     * Devuelve null si no se pudo resolver; la UI puede continuar con datos mínimos.
     */
    suspend fun resolveVideo(videoId: String): YouTubeSearchResult? = null

    suspend fun resolvePlaylist(url: String): YouTubePlaylistResult? = null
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

/**
 * Cliente HTTP de NewPipe (solo peticiones pequeñas: búsqueda e info de stream).
 *
 * NewPipe exige un [Downloader] global para hacer sus propias peticiones de red.
 * Este adaptador envuelve OkHttp (ya dependencia de la app) para esas peticiones.
 * La descarga del stream de audio en sí se hace con OkHttp directo (stream a archivo),
 * no con NewPipe, para no cargar bodies grandes en memoria.
 */
private val newPipeHttp = HttpClientProvider.default.newBuilder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .withNetworkPolicy()
    .build()

/** Downloader de NewPipe adaptado a OkHttp. */
private object NewPipeDownloader : Downloader() {
    override fun execute(request: org.schabi.newpipe.extractor.downloader.Request): NewPipeResponse {
        val builder = okhttp3.Request.Builder().url(request.url())
        request.headers().forEach { (name, values) ->
            values.forEach { builder.addHeader(name, it) }
        }
        val method = request.httpMethod()
        val body = request.dataToSend()
        if (body != null && body.isNotEmpty()) {
            builder.method(method, body.toRequestBody())
        } else {
            builder.method(method, null)
        }
        newPipeHttp.newCall(builder.build()).execute().use { okResp ->
            val headers = LinkedHashMap<String, MutableList<String>>()
            for (name in okResp.headers.names()) {
                headers[name] = okResp.headers.values(name).toMutableList()
            }
            val bodyText = okResp.body?.string() ?: ""
            return NewPipeResponse(
                okResp.code,
                okResp.message,
                headers,
                bodyText,
                okResp.request.url.toString()
            )
        }
    }
}

/**
 * Inicializa NewPipe (Downloader) una sola vez. Lo llaman el buscador y el servicio
 * antes de cualquier extracción. Si ya está inicializado, no hace nada.
 */
private val newPipeLock = Any()

internal fun ensureNewPipeInitialized() {
    synchronized(newPipeLock) {
        if (NewPipe.getDownloader() == null) {
            NewPipe.init(NewPipeDownloader)
        }
    }
}

/** Tiempo máximo de espera para una búsqueda o resolución de video de YouTube. */
private const val SEARCH_TIMEOUT_MS = 20_000L
private const val PLAYLIST_TIMEOUT_MS = 60_000L
private const val MAX_PLAYLIST_ITEMS = 5_000

/** Tipos de contenido que consideramos al buscar. */
private val SEARCH_CONTENT_TYPES = listOf("videos")

/**
 * Implementación real con NewPipe Extractor (v0.27.1, sin API key).
 *
 * Licencia GPLv3 — compatible con RetroMusicPlayer (también GPL v3).
 * No se hardcodea ninguna clave de API: extrae datos de endpoints públicos de YouTube.
 */
class NewPipeSearchProvider : YouTubeSearchProvider {

    override suspend fun search(query: String, maxResults: Int): List<YouTubeSearchResult> {
        return withContext(Dispatchers.Default) {
            try {
                withTimeout(SEARCH_TIMEOUT_MS) {
                    ensureNewPipeInitialized()
                    val service: YoutubeService = ServiceList.YouTube
                    val factory = YoutubeSearchQueryHandlerFactory.getInstance()
                    val handler = factory.fromQuery(query, SEARCH_CONTENT_TYPES, "")
                    val extractor = YoutubeSearchExtractor(service, handler)
                    // En NewPipeExtractor 0.27.1 getInitialPage() NO invoca fetchPage():
                    // sin esta llamada initialData sigue null y lanza NPE (se traducía
                    // a "0 resultados" en la UI). Hay que pedir la página primero.
                    extractor.fetchPage()
                    val page = extractor.getInitialPage()
                    val items = page.items
                    items.mapNotNull { item ->
                        if (item !is StreamInfoItem) return@mapNotNull null
                        val id = YouTubeInputParser.extractVideoId(item.url.orEmpty()) ?: return@mapNotNull null
                        val title = item.name
                        if (title.isNullOrBlank()) return@mapNotNull null
                        val thumbnails = item.thumbnails
                        val thumbnailUrl = thumbnails.firstOrNull()?.url
                        YouTubeSearchResult(
                            videoId = id,
                            title = title,
                            artist = item.uploaderName ?: "",
                            durationMs = item.duration,
                            thumbnailUrl = thumbnailUrl,
                            viewCount = item.viewCount
                        )
                    }.take(maxResults.coerceAtLeast(1))
                }
            } catch (e: TimeoutCancellationException) {
                Log.w("YouTubeSearch", "Búsqueda agotó ${SEARCH_TIMEOUT_MS}ms: $query", e)
                throw YouTubeSearchException("Tiempo de espera agotado", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("YouTubeSearch", "Búsqueda falló: $query", e)
                throw YouTubeSearchException(e.message ?: "Error de búsqueda", e)
            }
        }
    }

    override suspend fun resolveVideo(videoId: String): YouTubeSearchResult? {
        return withContext(Dispatchers.Default) {
            try {
                withTimeout(SEARCH_TIMEOUT_MS) {
                    ensureNewPipeInitialized()
                    val info = StreamInfo.getInfo(
                        ServiceList.YouTube,
                        YouTubeInputParser.watchUrl(videoId)
                    )
                    YouTubeSearchResult(
                        videoId = videoId,
                        title = info.name.orEmpty(),
                        artist = info.uploaderName.orEmpty(),
                        durationMs = info.duration,
                        thumbnailUrl = info.thumbnails.firstOrNull()?.url,
                        viewCount = info.viewCount
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.w("YouTubeSearch", "Resolución agotó ${SEARCH_TIMEOUT_MS}ms: $videoId", e)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("YouTubeSearch", "Resolución falló: $videoId", e)
                null
            }
        }
    }

    override suspend fun resolvePlaylist(url: String): YouTubePlaylistResult? {
        return withContext(Dispatchers.Default) {
            try {
                withTimeout(PLAYLIST_TIMEOUT_MS) {
                    ensureNewPipeInitialized()
                    val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
                    val items = mutableListOf<YouTubeSearchResult>()
                    val seenVideoIds = mutableSetOf<String>()
                    fun append(itemsToAdd: List<StreamInfoItem>) {
                        for (item in itemsToAdd) {
                            val videoId = YouTubeInputParser.extractVideoId(item.url.orEmpty()) ?: continue
                            val title = item.name?.takeIf { it.isNotBlank() } ?: continue
                            if (!seenVideoIds.add(videoId)) continue
                            if (items.size >= MAX_PLAYLIST_ITEMS) {
                                throw YouTubeSearchException("La playlist supera el límite de $MAX_PLAYLIST_ITEMS videos")
                            }
                            items += YouTubeSearchResult(
                                videoId = videoId,
                                title = title,
                                artist = item.uploaderName.orEmpty(),
                                durationMs = item.duration,
                                thumbnailUrl = item.thumbnails.firstOrNull()?.url,
                                viewCount = item.viewCount
                            )
                        }
                    }
                    append(info.relatedItems)
                    var nextPage = if (info.hasNextPage()) info.nextPage else null
                    while (nextPage != null) {
                        val page = PlaylistInfo.getMoreItems(ServiceList.YouTube, url, nextPage)
                        append(page.items)
                        nextPage = if (page.hasNextPage()) page.nextPage else null
                    }
                    YouTubePlaylistResult(
                        title = info.name?.takeIf { it.isNotBlank() } ?: "Playlist",
                        items = items
                    )
                }
            } catch (e: TimeoutCancellationException) {
                throw YouTubeSearchException("Tiempo de espera agotado al resolver la playlist", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: YouTubeSearchException) {
                throw e
            } catch (e: Exception) {
                throw YouTubeSearchException(e.message ?: "No se pudo resolver la playlist", e)
            }
        }
    }
}
