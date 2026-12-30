/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

data class TransferHttpResponse(
    val code: Int,
    val body: String,
    val retryAfterSeconds: Long? = null
)

/** Transporte HTTP inyectable para probar conectores sin red ni MockWebServer. */
fun interface TransferHttpTransport {
    @Throws(IOException::class)
    fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?
    ): TransferHttpResponse
}

open class TransferApiException(val code: Int, message: String) : Exception(message)
class TransferAuthException(message: String) : TransferApiException(401, message)
class TransferForbiddenException(message: String) : TransferApiException(403, message)
class TransferCancelledException : Exception("Sincronización cancelada")

/** Transporte real con OkHttp (timeouts/política de red provistos por el llamador). */
class OkHttpTransferTransport(
    private val client: OkHttpClient
) : TransferHttpTransport {
    override fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?
    ): TransferHttpResponse {
        val builder = Request.Builder().url(url)
        var hasAccept = false
        headers.forEach { (key, value) ->
            if (key.equals("Accept", ignoreCase = true)) hasAccept = true
            builder.header(key, value)
        }
        if (!hasAccept) builder.header("Accept", "application/json")
        val requestBody = body?.toRequestBody(JSON_MEDIA_TYPE)
        when (method.uppercase()) {
            "GET" -> builder.get()
            "POST" -> builder.post(requestBody ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
            "PUT" -> builder.put(requestBody ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
            "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(JSON_MEDIA_TYPE))
            "DELETE" -> if (requestBody != null) builder.delete(requestBody) else builder.delete()
            else -> throw IllegalArgumentException("Método HTTP no soportado: $method")
        }
        client.newCall(builder.build()).execute().use { response ->
            return TransferHttpResponse(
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
 * Cliente HTTP común de los conectores: reintenta 408/429/5xx y errores de red con backoff,
 * no reintenta 4xx de negocio, respeta Retry-After y consulta [shouldCancel] antes de cada
 * intento/espera. Los mensajes de error no incluyen tokens ni URLs con credenciales.
 */
class TransferHttpClient(
    private val transport: TransferHttpTransport,
    private val sleeper: (Long) -> Unit = { millis -> Thread.sleep(millis) },
    private val maxAttempts: Int = 3,
    private val baseBackoffMs: Long = 500L,
    private val shouldCancel: () -> Boolean = { false }
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts debe ser >= 1" }
    }

    fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        serviceName: String = "el servicio"
    ): String {
        var attempt = 1
        while (attempt <= maxAttempts) {
            checkCancelled()
            val response = try {
                transport.execute(method, url, headers, body)
            } catch (e: TransferCancelledException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= maxAttempts) {
                    throw TransferApiException(-1, "Sin conexión con $serviceName (${e.javaClass.simpleName})")
                }
                sleepBackoff(attempt)
                attempt++
                continue
            }
            checkCancelled()
            when {
                response.code in 200..299 -> return response.body
                response.code == 401 -> throw TransferAuthException(
                    "La sesión con $serviceName venció o no es válida"
                )
                response.code == 403 -> throw TransferForbiddenException(
                    forbiddenMessage(response.body, serviceName)
                )
                response.code == 429 -> {
                    if (attempt >= maxAttempts) {
                        throw TransferApiException(429, "$serviceName limitó las solicitudes (429)")
                    }
                    val retryAfter = response.retryAfterSeconds?.takeIf { it > 0L }?.times(1000L)
                    waitBeforeRetry((retryAfter ?: backoffFor(attempt)).coerceIn(0L, MAX_WAIT_MS))
                    attempt++
                }
                response.code == 408 || response.code in 500..599 -> {
                    if (attempt >= maxAttempts) {
                        throw TransferApiException(response.code, "$serviceName respondió HTTP ${response.code}")
                    }
                    sleepBackoff(attempt)
                    attempt++
                }
                else -> throw TransferApiException(
                    response.code,
                    apiErrorMessage(response.body, serviceName, response.code)
                )
            }
        }
        throw TransferApiException(-1, "No se pudo completar la solicitud a $serviceName")
    }

    private fun forbiddenMessage(body: String, serviceName: String): String {
        val detail = parseMessage(body)
        return buildString {
            append("$serviceName rechazó la operación (403): revisá permisos, cuota o si la playlist es tuya")
            if (!detail.isNullOrBlank()) append(" · ").append(detail.take(160))
        }
    }

    private fun apiErrorMessage(body: String, serviceName: String, code: Int): String {
        val detail = parseMessage(body)
        return buildString {
            append("$serviceName respondió HTTP $code")
            if (!detail.isNullOrBlank()) append(" · ").append(detail.take(160))
        }
    }

    /** Extrae solo el mensaje de error (nunca tokens) de formatos Google/Deezer/JSON:API. */
    private fun parseMessage(body: String): String? {
        if (body.isBlank()) return null
        return runCatching {
            val root = JsonParser.parseString(body)
            if (!root.isJsonObject) return@runCatching null
            val obj = root.asJsonObject
            val error = obj.get("error")
            when {
                error == null || error.isJsonNull -> obj.stringOrNull("message")
                error.isJsonPrimitive -> obj.stringOrNull("message") ?: error.asString
                error.isJsonObject -> {
                    val e = error.asJsonObject
                    e.stringOrNull("message") ?: e.stringOrNull("detail")
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun JsonObject.stringOrNull(key: String): String? {
        val value = get(key) ?: return null
        if (value.isJsonNull || !value.isJsonPrimitive) return null
        return runCatching { value.asString }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun checkCancelled() {
        if (shouldCancel()) throw TransferCancelledException()
    }

    private fun sleepBackoff(attempt: Int) = waitBeforeRetry(backoffFor(attempt))

    private fun backoffFor(attempt: Int): Long = baseBackoffMs * (1L shl (attempt - 1).coerceAtMost(10))

    private fun waitBeforeRetry(millis: Long) {
        checkCancelled()
        if (millis > 0L) sleeper(millis)
        checkCancelled()
    }

    private companion object {
        const val MAX_WAIT_MS = 60_000L
    }
}
