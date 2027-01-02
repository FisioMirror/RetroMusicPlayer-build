package code.name.monkey.retromusic.service.djia

import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.HttpRateLimiter
import code.name.monkey.retromusic.network.withNetworkPolicy
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.service.vault.isVaultContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.TimeUnit

class CloudAiMetadataProvider(
    context: Context,
    private val settingsStore: AiProviderSettingsStore,
    private val keyStore: AiProviderKeyStore
) {
    private val appContext = context.applicationContext
    @Volatile
    private var lastSuccessfulProvider: AiProviderId? = null
    private val client = HttpClientProvider.default.newBuilder()
        .withNetworkPolicy()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(65, TimeUnit.SECONDS)
        .callTimeout(80, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun handlesCurrentSelection(): Boolean = settingsStore.snapshot().provider != AiProviderId.NVIDIA

    fun currentProviderName(): String = settingsStore.snapshot().provider.displayName

    fun lastSuccessfulProviderName(): String? = lastSuccessfulProvider?.displayName

    fun clearLastSuccessfulProvider() {
        lastSuccessfulProvider = null
    }

    fun hasFallbackProviders(): Boolean = settingsStore.fallbackProviders().any { keyStore.has(it) }

    suspend fun suggest(
        song: Song,
        currentGenre: String? = null
    ): Result<AiMetadataSuggestion> = withContext(Dispatchers.IO) {
        val selected = settingsStore.snapshot()
        if (song.isVaultContent(appContext)) {
            return@withContext Result.failure(
                AiProviderException("El contenido del baúl no se puede enviar a un proveedor cloud.", selected.provider)
            )
        }
        if (selected.provider == AiProviderId.NVIDIA) {
            return@withContext Result.failure(
                AiProviderException("Selecioná NVIDIA AI o un proveedor cloud configurado.", selected.provider)
            )
        }
        if (!selected.enabled || !selected.consent) {
            return@withContext Result.failure(
                AiProviderException("Activá el proveedor y confirmá el consentimiento antes de continuar.", selected.provider)
            )
        }
        if (!PreferenceUtil.networkMetadataEnabled) {
            return@withContext Result.failure(
                AiProviderException("La red de metadatos está desactivada en Ajustes.", selected.provider)
            )
        }
        suggestWithProviders(
            providers = listOf(selected.provider) + settingsStore.fallbackProviders(),
            song = song,
            currentGenre = currentGenre,
            fallbackProvider = selected.provider
        )
    }

    /** Intenta sólo proveedores cloud que el usuario configuró y autorizó previamente. */
    suspend fun suggestFallback(
        song: Song,
        currentGenre: String? = null
    ): Result<AiMetadataSuggestion> = withContext(Dispatchers.IO) {
        val selected = settingsStore.snapshot()
        if (song.isVaultContent(appContext)) {
            return@withContext Result.failure(
                AiProviderException("El contenido del baúl no se puede enviar a un proveedor cloud.", selected.provider)
            )
        }
        if (!PreferenceUtil.networkMetadataEnabled) {
            return@withContext Result.failure(
                AiProviderException("La red de metadatos está desactivada en Ajustes.", selected.provider)
            )
        }
        val providers = settingsStore.fallbackProviders()
        if (providers.isEmpty()) {
            return@withContext Result.failure(
                AiProviderException("No hay otro proveedor cloud configurado y consentido.", selected.provider)
            )
        }
        suggestWithProviders(
            providers = providers,
            song = song,
            currentGenre = currentGenre,
            fallbackProvider = selected.provider
        )
    }

    private suspend fun suggestWithProviders(
        providers: List<AiProviderId>,
        song: Song,
        currentGenre: String?,
        fallbackProvider: AiProviderId
    ): Result<AiMetadataSuggestion> {
        var firstError: AiProviderException? = null
        for (provider in providers) {
            val result = suggestWithProvider(
                provider = provider,
                settings = settingsStore.settingsFor(provider),
                song = song,
                currentGenre = currentGenre
            )
            if (result.isSuccess) {
                lastSuccessfulProvider = provider
                return result
            }
            val error = result.exceptionOrNull() as? AiProviderException
                ?: AiProviderException("El proveedor ${provider.displayName} falló.", provider)
            if (firstError == null) firstError = error
        }
        return Result.failure(
            firstError ?: AiProviderException("Ningún proveedor cloud está configurado.", fallbackProvider)
        )
    }

    private suspend fun suggestWithProvider(
        provider: AiProviderId,
        settings: AiProviderSettings,
        song: Song,
        currentGenre: String?
    ): Result<AiMetadataSuggestion> = withContext(Dispatchers.IO) {
        if (provider == AiProviderId.NVIDIA) {
            return@withContext Result.failure(
                AiProviderException("Proveedor no soportado.", provider)
            )
        }
        val apiKey = keyStore.get(provider)
        if (apiKey.isNullOrBlank()) {
            return@withContext Result.failure(
                AiProviderException("Falta configurar la API key de ${provider.displayName}.", provider)
            )
        }
        val model = settings.model.trim().ifBlank { provider.defaultModel }
        val accountId = settings.accountId.trim()
        try {
            validateModel(provider, model)
            if (provider.requiresAccountId) validateAccountId(accountId)
            val request = buildRequest(provider, model, accountId, apiKey, song, currentGenre)
            HttpRateLimiter.acquire("cloud_ai_${provider.id}", CLOUD_AI_INTERVAL_MS)
            val responseText = client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = NvidiaAiErrorMessages.httpDetail(body)
                    throw AiProviderException(
                        buildString {
                            append(provider.displayName).append(" respondió HTTP ").append(response.code)
                            if (!detail.isNullOrBlank()) append(" · ").append(detail)
                        },
                        provider,
                        httpCode = response.code
                    )
                }
                body
            }
            val content = extractContent(provider, responseText)
                ?: throw AiProviderException("El proveedor devolvió una respuesta vacía.", provider)
            Result.success(AiMetadataContract.parseSuggestion(content, provider))
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiProviderException) {
            Result.failure(e)
        } catch (e: IOException) {
            Result.failure(
                AiProviderException(
                    "No se pudo conectar con ${provider.displayName} (${e.javaClass.simpleName}). " +
                        "Revisá la conexión, el proxy/VPN, la fecha/hora del dispositivo y TLS.",
                    provider,
                    e
                )
            )
        } catch (e: JSONException) {
            Result.failure(AiProviderException("El proveedor devolvió JSON inválido.", provider, e))
        } catch (e: Exception) {
            Result.failure(
                AiProviderException(
                    "No se pudo procesar la respuesta de ${provider.displayName} (${e.javaClass.simpleName}).",
                    provider,
                    e
                )
            )
        }
    }

    internal fun buildRequest(
        provider: AiProviderId,
        model: String,
        accountId: String,
        apiKey: String,
        song: Song,
        currentGenre: String?
    ): Request {
        val userPrompt = AiMetadataContract.userPrompt(song, currentGenre)
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", AiMetadataContract.systemPrompt()))
            .put(JSONObject().put("role", "user").put("content", userPrompt))
        val body = when (provider) {
            AiProviderId.GEMINI -> JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "role",
                            "user"
                        ).put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    )
                )
                .put(
                    "generationConfig",
                    JSONObject().put("temperature", 0.1).put("maxOutputTokens", 256)
                )
                .toString()
            AiProviderId.OPENROUTER -> JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("temperature", 0.1)
                .put("max_tokens", 256)
                .toString()
            AiProviderId.HUGGING_FACE -> JSONObject()
                .put("inputs", "${AiMetadataContract.systemPrompt()}\n$userPrompt")
                .put(
                    "parameters",
                    JSONObject()
                        .put("max_new_tokens", 256)
                        .put("temperature", 0.1)
                        .put("return_full_text", false)
                )
                .toString()
            AiProviderId.CLOUDFLARE -> JSONObject()
                .put("messages", messages)
                .toString()
            AiProviderId.NVIDIA -> throw AiProviderException("Proveedor no soportado.", provider)
        }
        val url = when (provider) {
            AiProviderId.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            AiProviderId.OPENROUTER -> "https://openrouter.ai/api/v1/chat/completions"
            AiProviderId.HUGGING_FACE -> "https://api-inference.huggingface.co/models/$model"
            AiProviderId.CLOUDFLARE ->
                "https://api.cloudflare.com/client/v4/accounts/$accountId/ai/run/$model"
            AiProviderId.NVIDIA -> throw AiProviderException("Proveedor no soportado.", provider)
        }
        return Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .apply {
                when (provider) {
                    AiProviderId.GEMINI -> header("x-goog-api-key", apiKey)
                    else -> header("Authorization", "Bearer $apiKey")
                }
            }
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    internal fun extractContent(provider: AiProviderId, body: String): String? = when (provider) {
        AiProviderId.GEMINI -> JSONObject(body)
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?.optJSONObject(0)
            ?.optString("text")
            ?.takeIf(String::isNotBlank)
        AiProviderId.OPENROUTER -> JSONObject(body)
            .optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            ?.takeIf(String::isNotBlank)
        AiProviderId.HUGGING_FACE -> {
            val value = JSONTokener(body).nextValue()
            when (value) {
                is JSONArray -> value.optJSONObject(0)?.optString("generated_text")?.takeIf(String::isNotBlank)
                is JSONObject -> value.optString("generated_text")?.takeIf(String::isNotBlank)
                else -> null
            }
        }
        AiProviderId.CLOUDFLARE -> {
            val root = JSONObject(body)
            val result = root.optJSONObject("result")
            result?.optString("response")?.takeIf(String::isNotBlank)
                ?: result?.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                    ?.optString("content")?.takeIf(String::isNotBlank)
                ?: root.optString("response")?.takeIf(String::isNotBlank)
        }
        AiProviderId.NVIDIA -> null
    }

    private fun validateModel(provider: AiProviderId, model: String) {
        if (model.isBlank() || model.length > 200 || !model.matches(Regex("[A-Za-z0-9_./:@-]+"))) {
            throw AiProviderException("El modelo de ${provider.displayName} no es válido.", provider)
        }
    }

    private fun validateAccountId(accountId: String) {
        if (accountId.isBlank() || accountId.length > 200 ||
            !accountId.matches(Regex("[A-Za-z0-9_-]+"))
        ) {
            throw AiProviderException("El account ID de Cloudflare no es válido.", AiProviderId.CLOUDFLARE)
        }
    }

    private companion object {
        const val CLOUD_AI_INTERVAL_MS = 1_100L
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
