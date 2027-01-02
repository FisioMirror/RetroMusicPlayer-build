/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.HttpRateLimiter
import code.name.monkey.retromusic.network.withNetworkPolicy
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.service.vault.isVaultContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import code.name.monkey.retromusic.network.HttpClientProvider

data class AiMetadataSuggestion(
    val title: String?,
    val artist: String?,
    val album: String?,
    val year: Int?,
    val genre: String?
)

class NvidiaAiException(
    message: String,
    cause: Throwable? = null,
    val httpCode: Int? = null
) : Exception(message, cause)

/**
 * Optional cloud metadata proposal. Requests contain tags only: never a file path, file name,
 * audio bytes, lyrics, or vault content. The UI must obtain consent before calling [suggest].
 */
class NvidiaAiMetadataAssistant(
    private val keyProvider: NvidiaAiKeyProvider,
    private val cloudProvider: CloudAiMetadataProvider? = null,
    context: Context? = null
) {
    private val appContext = context?.applicationContext
    private val client = HttpClientProvider.default.newBuilder()
        .withNetworkPolicy()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(65, TimeUnit.SECONDS)
        .callTimeout(80, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun currentProviderName(): String =
        cloudProvider?.currentProviderName() ?: AiProviderId.NVIDIA.displayName

    fun lastProviderName(): String =
        cloudProvider?.lastSuccessfulProviderName() ?: currentProviderName()

    fun requiresNvidiaKey(): Boolean = cloudProvider?.handlesCurrentSelection() != true

    fun hasCloudFallback(): Boolean = cloudProvider?.hasFallbackProviders() == true

    suspend fun suggest(
        song: Song,
        currentGenre: String? = null
    ): Result<AiMetadataSuggestion> = withContext(Dispatchers.IO) {
        cloudProvider?.clearLastSuccessfulProvider()
        if (appContext != null && song.isVaultContent(appContext)) {
            return@withContext Result.failure(
                NvidiaAiException("El contenido del baúl no se puede enviar a un proveedor cloud.")
            )
        }
        if (cloudProvider?.handlesCurrentSelection() == true) {
            return@withContext cloudProvider.suggest(song, currentGenre)
        }
        val primary = suggestWithNvidia(song, currentGenre)
        if (primary.isSuccess || cloudProvider == null) return@withContext primary
        val fallback = cloudProvider.suggestFallback(song, currentGenre)
        if (fallback.isSuccess) fallback else primary
    }

    private suspend fun suggestWithNvidia(
        song: Song,
        currentGenre: String?
    ): Result<AiMetadataSuggestion> = withContext(Dispatchers.IO) {
        val apiKey = try {
            keyProvider.apiKey
        } catch (e: Exception) {
            return@withContext Result.failure(
                NvidiaAiException("No se pudo leer la clave de NVIDIA guardada.", e)
            )
        }
        if (apiKey.isBlank()) {
            return@withContext Result.failure(NvidiaAiException("Falta configurar la API key de NVIDIA."))
        }

        val requestBody = try {
            buildRequestBody(song, currentGenre)
        } catch (e: JSONException) {
            return@withContext Result.failure(NvidiaAiException("No se pudo preparar la metadata.", e))
        }
        val request = Request.Builder()
            .url(ENDPOINT)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        try {
            HttpRateLimiter.acquire(
                HttpRateLimiter.NVIDIA_AI,
                HttpRateLimiter.NVIDIA_AI_INTERVAL_MS
            )
            client.newCall(request).execute().use { response ->
                val responseText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = NvidiaAiErrorMessages.httpDetail(responseText)
                    return@withContext Result.failure(
                        NvidiaAiException(
                            buildString {
                                append("NVIDIA AI respondió HTTP ${response.code} al solicitar metadata.")
                                if (!detail.isNullOrBlank()) append(" ").append(detail)
                            },
                            httpCode = response.code
                        )
                    )
                }
                val content = JSONObject(responseText)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.takeIf(String::isNotBlank)
                    ?: return@withContext Result.failure(
                        NvidiaAiException("NVIDIA AI devolvió una respuesta vacía.")
                    )
                Result.success(parseSuggestion(content))
            }
        } catch (e: IOException) {
            Result.failure(NvidiaAiException(NvidiaAiErrorMessages.networkMessage(e), e))
        } catch (e: JSONException) {
            Result.failure(NvidiaAiException("NVIDIA AI devolvió metadata inválida.", e))
        } catch (e: NvidiaAiException) {
            Result.failure(e)
        }
    }

    private fun buildRequestBody(
        song: Song,
        currentGenre: String?
    ): String {
        val current = JSONObject().apply {
            putIfPresent("title", song.title)
            putIfPresent("artist", song.artistName)
            putIfPresent("album", song.albumName)
            if (song.year > 0) put("year", song.year)
            putIfPresent("genre", currentGenre)
        }
        val prompt = JSONObject()
            .put("current_tags", current)
            .toString()
        val messages = JSONArray()
            .put(
                JSONObject()
                    .put("role", "system")
                    .put(
                        "content",
                        "Proponé metadata musical solo si los datos de entrada la respaldan. " +
                            "No inventes campos inciertos. Respondé únicamente JSON con title, artist, " +
                            "album, year y genre; usá null para campos inciertos."
                    )
            )
            .put(JSONObject().put("role", "user").put("content", prompt))
        return JSONObject()
            .put("model", MODEL)
            .put("messages", messages)
            .put("temperature", 0.1)
            .put("max_tokens", 256)
            .put(
                "chat_template_kwargs",
                JSONObject().put("enable_thinking", false)
            )
            .toString()
    }

    internal fun parseSuggestion(content: String): AiMetadataSuggestion {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw NvidiaAiException("NVIDIA AI no devolvió un objeto JSON.")
        }
        val json = JSONObject(content.substring(start, end + 1))
        val suggestion = AiMetadataSuggestion(
            title = json.safeString("title"),
            artist = json.safeString("artist"),
            album = json.safeString("album"),
            year = json.optInt("year", -1).takeIf { it in MIN_YEAR..MAX_YEAR },
            genre = json.safeString("genre")
        )
        if (
            suggestion.title == null && suggestion.artist == null && suggestion.album == null &&
            suggestion.year == null && suggestion.genre == null
        ) {
            throw NvidiaAiException("NVIDIA AI no encontró campos de metadata utilizables.")
        }
        return suggestion
    }

    private fun JSONObject.putIfPresent(key: String, value: String?) {
        value?.trim()?.takeIf(String::isNotEmpty)?.let { put(key, it.take(MAX_FIELD_LENGTH)) }
    }

    private fun JSONObject.safeString(key: String): String? =
        optString(key)
            .trim()
            .takeIf { it.isNotEmpty() && it != "null" }
            ?.take(MAX_FIELD_LENGTH)

    private companion object {
        const val ENDPOINT = "https://integrate.api.nvidia.com/v1/chat/completions"
        // Modelo compacto con endpoint gratuito verificado en el catálogo oficial de NVIDIA.
        const val MODEL = "nvidia/nemotron-3.5-bolt-e4b"
        const val MAX_FIELD_LENGTH = 200
        const val MIN_YEAR = 1880
        const val MAX_YEAR = 2100
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
