package code.name.monkey.retromusic.youtube

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response as NewPipeResponse
import org.schabi.newpipe.extractor.services.youtube.YoutubeService
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeSearchExtractor
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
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

/** Proveedor de búsqueda de YouTube. */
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
private val newPipeHttp = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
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
        val okResp = newPipeHttp.newCall(builder.build()).execute()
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

/** Tiempo máximo de espera para una búsqueda de YouTube. */
private const val SEARCH_TIMEOUT_MS = 20_000L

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
                        val url = item.url
                        val id = extractYouTubeVideoId(url)
                        val title = item.name
                        if (id.isBlank() || title.isNullOrBlank()) return@mapNotNull null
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
                // withTimeout lanza TimeoutCancellationException (subclase de
                // CancellationException): es un fallo de red, no una cancelación del
                // caller; se devuelve vacío igual que cualquier otro error.
                Log.w("YouTubeSearch", "Búsqueda agotó ${SEARCH_TIMEOUT_MS}ms: $query", e)
                emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Búsqueda falló (sin red, YouTube cambió, etc.): devolvemos vacía sin romper la UI.
                Log.w("YouTubeSearch", "Búsqueda falló: $query", e)
                emptyList()
            }
        }
    }
}

/**
 * Extrae el `videoId` de una URL de YouTube devuelta por NewPipe (ej.
 * `https://www.youtube.com/watch?v=VIDEO_ID&...`). Si no trae parámetro `v=`,
 * devuelve la URL tal cual (o vacía si es null).
 */
private fun extractYouTubeVideoId(url: String?): String {
    val param = "v="
    return url?.let { u ->
        val start = u.indexOf(param)
        if (start >= 0) {
            u.substring(start + param.length).takeWhile { it != '&' && it != '#' && it != '?' }
        } else {
            u
        }
    } ?: ""
}
