/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.spotify

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

data class SpotifyHttpResponse(
    val code: Int,
    val body: String,
    val retryAfterSeconds: Long? = null
)

/** Transporte HTTP inyectable para probar reintentos, cancelación y dry-run sin red. */
fun interface SpotifyHttpTransport {
    @Throws(IOException::class)
    fun execute(method: String, url: String, accessToken: String, body: String?): SpotifyHttpResponse
}

open class SpotifyApiException(val code: Int, message: String) : Exception(message)
class SpotifyAuthException(message: String) : SpotifyApiException(401, message)
class SpotifyForbiddenException(message: String) : SpotifyApiException(403, message)
class SpotifyCancelledException : Exception("Sincronización con Spotify cancelada")

/** Transporte real con OkHttp (el cliente ya trae timeouts y política de red del proyecto). */
class OkHttpSpotifyTransport(
    private val client: OkHttpClient
) : SpotifyHttpTransport {
    override fun execute(
        method: String,
        url: String,
        accessToken: String,
        body: String?
    ): SpotifyHttpResponse {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
        val requestBody = body?.toRequestBody(JSON_MEDIA_TYPE)
        when (method.uppercase()) {
            "GET" -> builder.get()
            "POST" -> builder.post(requestBody ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
            "PUT" -> builder.put(requestBody ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
            "DELETE" -> builder.delete(requestBody)
            else -> throw IllegalArgumentException("Método HTTP no soportado: $method")
        }
        client.newCall(builder.build()).execute().use { response ->
            return SpotifyHttpResponse(
                code = response.code,
                body = response.body?.string().orEmpty(),
                retryAfterSeconds = response.header("Retry-After")
                    ?.trim()
                    ?.toLongOrNull()
                    ?.takeIf { it >= 0L }
            )
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/**
 * Cliente de la Web API de Spotify (Plan A).
 *
 * - Errores 401 → [SpotifyAuthException]; 403 → [SpotifyForbiddenException] (falta scope o la
 *   playlist no es del usuario); el resto de 4xx → [SpotifyApiException] sin reintento.
 * - 429 respeta `Retry-After`; 408/5xx y errores de red reintentan con backoff exponencial.
 * - [shouldCancel] se consulta antes de cada intento y antes/después de cada espera; al
 *   cancelarse lanza [SpotifyCancelledException] sin seguir escribiendo.
 * - Los mensajes de error nunca incluyen tokens ni cuerpos con datos sensibles.
 */
class SpotifyApiClient(
    private val transport: SpotifyHttpTransport,
    private val sleeper: (Long) -> Unit = { millis -> Thread.sleep(millis) },
    private val maxAttempts: Int = 3,
    private val baseBackoffMs: Long = 500L,
    private val shouldCancel: () -> Boolean = { false }
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts debe ser >= 1" }
    }

    fun currentUser(accessToken: String): SpotifyAccount {
        val json = parseObject(request("GET", "$API_BASE/v1/me", accessToken))
        val id = json.stringOrNull("id")
            ?: throw SpotifyApiException(0, "El perfil de Spotify no incluyó un id")
        return SpotifyAccount(id, json.stringOrNull("display_name"))
    }

    fun searchTracks(accessToken: String, query: String, limit: Int = 5): List<SpotifyRemoteTrack> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val url = "$API_BASE/v1/search?q=${encode(clean)}&type=track&limit=${limit.coerceIn(1, 10)}"
        val json = parseObject(request("GET", url, accessToken))
        val items = json.obj("tracks")?.array("items") ?: return emptyList()
        return items.mapNotNull { element ->
            val obj = element.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@mapNotNull null
            parseTrack(obj)
        }
    }

    fun currentUserPlaylists(accessToken: String): List<SpotifyPlaylistRef> {
        val result = mutableListOf<SpotifyPlaylistRef>()
        var offset = 0
        var pages = 0
        while (pages < 10) {
            val url = "$API_BASE/v1/me/playlists?limit=50&offset=$offset"
            val json = parseObject(request("GET", url, accessToken))
            val items = json.array("items") ?: break
            if (items.size() == 0) break
            items.forEach { element ->
                val obj = element.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@forEach
                val id = obj.stringOrNull("id") ?: return@forEach
                val name = obj.stringOrNull("name") ?: ""
                val ownerId = obj.obj("owner")?.stringOrNull("id")
                // Desde feb-2026 Spotify renombró `tracks` a `items`; toleramos ambos.
                val count = obj.obj("items")?.intOrNull("total")
                    ?: obj.obj("tracks")?.intOrNull("total")
                    ?: 0
                result += SpotifyPlaylistRef(id, name, ownerId, count)
            }
            pages++
            val next = json.stringOrNull("next")
            if (next.isNullOrBlank()) break
            offset += items.size()
            if (items.size() < 50) break
        }
        return result
    }

    /**
     * Tracks de una playlist remota con metadatos (para importarla a la biblioteca local).
     * Página como [playlistTrackUris] pero devuelve [SpotifyRemoteTrack] completo.
     */
    fun playlistTracks(accessToken: String, playlistId: String): List<SpotifyRemoteTrack> {
        val result = mutableListOf<SpotifyRemoteTrack>()
        var offset = 0
        var pages = 0
        while (pages < 50) {
            val url = "$API_BASE/v1/playlists/${encodePath(playlistId)}/items?limit=100&offset=$offset"
            val json = parseObject(request("GET", url, accessToken))
            val items = json.array("items") ?: break
            if (items.size() == 0) break
            items.forEach { element ->
                val obj = element.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@forEach
                if (obj.stringOrNull("is_local") == "true" || obj.boolOrNull("is_local") == true) {
                    return@forEach
                }
                val track = obj.obj("track") ?: obj.obj("item") ?: return@forEach
                result += parseTrack(track) ?: return@forEach
            }
            pages++
            offset += items.size()
            if (items.size() < 100) break
        }
        return result
    }

    fun playlistTrackUris(accessToken: String, playlistId: String): List<String> {
        val result = mutableListOf<String>()
        var offset = 0
        var pages = 0
        while (pages < 50) {
            val url = "$API_BASE/v1/playlists/${encodePath(playlistId)}/items?limit=100&offset=$offset"
            val json = parseObject(request("GET", url, accessToken))
            val items = json.array("items") ?: break
            if (items.size() == 0) break
            items.forEach { element ->
                val obj = element.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@forEach
                if (obj.stringOrNull("is_local") == "true" || obj.boolOrNull("is_local") == true) {
                    return@forEach
                }
                val track = obj.obj("track") ?: obj.obj("item")
                val uri = track?.stringOrNull("uri") ?: obj.stringOrNull("uri")
                if (uri != null && uri.startsWith("spotify:track:")) result += uri
            }
            pages++
            offset += items.size()
            if (items.size() < 100) break
        }
        return result
    }

    fun createPlaylist(
        accessToken: String,
        userId: String,
        name: String,
        description: String = "",
        public: Boolean = false
    ): SpotifyPlaylistRef {
        val payload = JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            addProperty("public", public)
        }
        // La API actual (feb-2026) crea playlists del usuario autenticado en /me/playlists;
        // /users/{id}/playlists quedó retirada y responde 403. El id del dueño se conserva
        // solo como metadato del resultado.
        val url = "$API_BASE/v1/me/playlists"
        val response = parseObject(request("POST", url, accessToken, payload.toString()))
        val id = response.stringOrNull("id")
            ?: throw SpotifyApiException(0, "Spotify no devolvió el id de la playlist creada")
        return SpotifyPlaylistRef(
            id = id,
            name = response.stringOrNull("name") ?: name,
            ownerId = response.obj("owner")?.stringOrNull("id") ?: userId,
            trackCount = 0
        )
    }

    fun addPlaylistItems(accessToken: String, playlistId: String, uris: List<String>): Int {
        var added = 0
        for (chunk in SpotifyPlaylistProtocol.chunkUris(uris)) {
            checkCancelled()
            val payload = JsonObject().apply {
                add("uris", com.google.gson.JsonArray().apply { chunk.forEach { add(it) } })
            }
            val url = "$API_BASE/v1/playlists/${encodePath(playlistId)}/items"
            request("POST", url, accessToken, payload.toString())
            added += chunk.size
        }
        return added
    }

    fun setPlaylistItems(accessToken: String, playlistId: String, uris: List<String>): Int {
        val chunks = SpotifyPlaylistProtocol.chunkUris(uris)
        if (chunks.isEmpty()) {
            val payload = JsonObject().apply { add("uris", com.google.gson.JsonArray()) }
            val url = "$API_BASE/v1/playlists/${encodePath(playlistId)}/items"
            request("PUT", url, accessToken, payload.toString())
            return 0
        }
        checkCancelled()
        val first = JsonObject().apply {
            add("uris", com.google.gson.JsonArray().apply { chunks.first().forEach { add(it) } })
        }
        val url = "$API_BASE/v1/playlists/${encodePath(playlistId)}/items"
        request("PUT", url, accessToken, first.toString())
        var written = chunks.first().size
        for (chunk in chunks.drop(1)) {
            checkCancelled()
            val payload = JsonObject().apply {
                add("uris", com.google.gson.JsonArray().apply { chunk.forEach { add(it) } })
            }
            request("POST", url, accessToken, payload.toString())
            written += chunk.size
        }
        return written
    }

    private fun request(
        method: String,
        url: String,
        accessToken: String,
        body: String? = null
    ): String {
        var attempt = 1
        var lastException: Exception? = null
        while (attempt <= maxAttempts) {
            checkCancelled()
            val response: SpotifyHttpResponse = try {
                transport.execute(method, url, accessToken, body)
            } catch (e: SpotifyCancelledException) {
                throw e
            } catch (e: IOException) {
                lastException = e
                if (attempt >= maxAttempts) {
                    throw SpotifyApiException(-1, "Sin conexión con Spotify (${e.javaClass.simpleName})")
                }
                sleepBackoff(attempt)
                attempt++
                continue
            }
            checkCancelled()
            when {
                response.code in 200..299 -> return response.body
                response.code == 401 -> throw SpotifyAuthException("La sesión de Spotify venció o no es válida")
                response.code == 403 -> throw SpotifyForbiddenException(
                    "Spotify rechazó la operación (403): revisá los permisos de la app o la playlist"
                )
                response.code == 429 -> {
                    if (attempt >= maxAttempts) {
                        throw SpotifyApiException(429, "Spotify limitó las solicitudes (429)")
                    }
                    val waitMs = (response.retryAfterSeconds?.takeIf { it > 0L }?.times(1000L))
                        ?: backoffFor(attempt)
                    waitBeforeRetry(waitMs.coerceIn(0L, MAX_WAIT_MS))
                    attempt++
                }
                response.code == 408 || response.code in 500..599 -> {
                    if (attempt >= maxAttempts) {
                        throw SpotifyApiException(response.code, "Spotify respondió HTTP ${response.code}")
                    }
                    sleepBackoff(attempt)
                    attempt++
                }
                else -> throw SpotifyApiException(
                    response.code,
                    "Spotify respondió HTTP ${response.code}"
                )
            }
        }
        throw lastException ?: SpotifyApiException(-1, "No se pudo completar la solicitud a Spotify")
    }

    private fun sleepBackoff(attempt: Int) {
        waitBeforeRetry(backoffFor(attempt).coerceIn(0L, MAX_WAIT_MS))
    }

    private fun waitBeforeRetry(millis: Long) {
        checkCancelled()
        if (millis > 0L) sleeper(millis)
        checkCancelled()
    }

    private fun backoffFor(attempt: Int): Long {
        return baseBackoffMs shl (attempt - 1).coerceIn(0, 6)
    }

    private fun checkCancelled() {
        if (shouldCancel()) throw SpotifyCancelledException()
    }

    private fun parseObject(body: String): JsonObject {
        return try {
            val element = JsonParser.parseString(body)
            if (element.isJsonObject) element.asJsonObject
            else throw SpotifyApiException(0, "Respuesta de Spotify inválida")
        } catch (e: SpotifyApiException) {
            throw e
        } catch (_: Exception) {
            throw SpotifyApiException(0, "Respuesta de Spotify inválida")
        }
    }

    private fun parseTrack(obj: JsonObject): SpotifyRemoteTrack? {
        val id = obj.stringOrNull("id") ?: return null
        val uri = obj.stringOrNull("uri") ?: "spotify:track:$id"
        val title = obj.stringOrNull("name") ?: return null
        val artists = obj.array("artists")?.mapNotNull { artistElement ->
            artistElement.takeIf(JsonElement::isJsonObject)?.asJsonObject?.stringOrNull("name")
        }.orEmpty()
        val album = obj.obj("album")?.stringOrNull("name").orEmpty()
        return SpotifyRemoteTrack(
            id = id,
            uri = uri,
            title = title,
            artist = artists.joinToString(", "),
            album = album
        )
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val value = get(key) ?: return null
        if (value.isJsonNull) return null
        return runCatching { value.asString }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.intOrNull(key: String): Int? {
        val value = get(key) ?: return null
        return runCatching { value.asInt }.getOrNull()
    }

    private fun JsonObject.boolOrNull(key: String): Boolean? {
        val value = get(key) ?: return null
        return runCatching { value.asBoolean }.getOrNull()
    }

    private fun JsonObject.obj(key: String): JsonObject? {
        val value = get(key) ?: return null
        return value.takeIf(JsonElement::isJsonObject)?.asJsonObject
    }

    private fun JsonObject.array(key: String): com.google.gson.JsonArray? {
        val value = get(key) ?: return null
        return value.takeIf(JsonElement::isJsonArray)?.asJsonArray
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun encodePath(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private companion object {
        const val API_BASE = "https://api.spotify.com"
        const val MAX_WAIT_MS = 60_000L
    }
}
