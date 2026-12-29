/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.HttpRateLimiter
import code.name.monkey.retromusic.network.withNetworkPolicy
import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Motor cloud opcional para B6; requiere consentimiento explícito y API key del usuario. */
class RemoteLyricsTranslationEngine(
    private val keyProvider: NvidiaAiKeyProvider,
    private val client: OkHttpClient = HttpClientProvider.default.newBuilder()
        .withNetworkPolicy()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(65, TimeUnit.SECONDS)
        .callTimeout(80, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
) : LyricsTranslator.TranslatorEngine {

    override val id: String = "nvidia-cloud-v1"

    @Volatile
    override var lastError: String? = null
        private set

    override fun translate(text: String, targetLang: String): String {
        lastError = null
        if (!runCatching { PreferenceUtil.lyricsCloudTranslationEnabled }.getOrDefault(false)) {
            return fail("Falta el consentimiento explícito para enviar letras a NVIDIA.", text)
        }
        if (!runCatching { PreferenceUtil.networkMetadataEnabled }.getOrDefault(false)) {
            return fail("La red de metadatos está desactivada.", text)
        }
        val apiKey = try {
            keyProvider.apiKey
        } catch (e: Exception) {
            return fail("No se pudo leer la API key de NVIDIA.", text)
        }
        if (apiKey.isBlank()) return fail("Falta configurar la API key de NVIDIA.", text)
        if (targetLang.isBlank()) return text

        val request = try {
            Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .post(buildBody(text, targetLang).toRequestBody(JSON_MEDIA_TYPE))
                .build()
        } catch (e: Exception) {
            return fail("No se pudo preparar la traducción.", text)
        }

        return try {
            runBlocking {
                HttpRateLimiter.acquire(HttpRateLimiter.NVIDIA_AI, HttpRateLimiter.NVIDIA_AI_INTERVAL_MS)
            }
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return fail("NVIDIA AI respondió HTTP ${response.code}.", text)
                }
                val content = JSONObject(response.body?.string().orEmpty())
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.trim()
                    .orEmpty()
                if (content.isBlank()) return fail("NVIDIA AI devolvió una respuesta vacía.", text)
                if (content.lines().size != text.lines().size) {
                    return fail("NVIDIA AI no respetó el número de líneas; no se guardó la traducción.", text)
                }
                content
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail("No se pudo conectar con NVIDIA AI (${e.javaClass.simpleName}).", text)
        }
    }

    private fun buildBody(text: String, targetLang: String): String {
        val messages = JSONArray()
            .put(
                JSONObject()
                    .put("role", "system")
                    .put(
                        "content",
                        "Traducí la letra al idioma indicado. Respondé solamente el texto traducido, " +
                            "sin introducciones ni explicaciones y conservando exactamente el mismo número de líneas."
                    )
            )
            .put(
                JSONObject()
                    .put("role", "user")
                    .put(
                        "content",
                        JSONObject()
                            .put("target_language", targetLang)
                            .put("lyrics", text)
                            .toString()
                    )
            )
        return JSONObject()
            .put("model", MODEL)
            .put("messages", messages)
            .put("temperature", 0.2)
            .put("max_tokens", 2048)
            .toString()
    }

    private fun fail(message: String, original: String): String {
        lastError = message
        return original
    }

    private companion object {
        const val ENDPOINT = "https://integrate.api.nvidia.com/v1/chat/completions"
        const val MODEL = "qwen/qwen4-35b-a3b"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
