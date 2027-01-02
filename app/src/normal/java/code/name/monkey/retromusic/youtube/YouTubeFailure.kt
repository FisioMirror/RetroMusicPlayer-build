/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import java.io.IOException

/** Tipo de fallo de descarga de YouTube (N2/N4) para reintentos y mensajes claros. */
enum class YouTubeFailureKind {
    NETWORK,
    RATE_LIMITED,
    SERVER_ERROR,
    FORBIDDEN,
    EXTRACTION,
    NO_STREAM,
    UNSUPPORTED_FORMAT,
    INVALID_URL,
    DISABLED,
    STORAGE,
    UNKNOWN;

    /** Sólo los fallos transitorios se reintentan; 403/PoToken, extracción o falta de stream no. */
    val isRetryable: Boolean
        get() = this == NETWORK || this == RATE_LIMITED || this == SERVER_ERROR
}

/** Fallo clasificado de una descarga (sin dependencias de Android: testeable en JVM). */
data class YouTubeFailure(
    val kind: YouTubeFailureKind,
    val detail: String? = null,
    val httpCode: Int? = null
)

/**
 * Política de reintentos y clasificación de errores del POC de YouTube.
 *
 * - Reintenta sólo fallos transitorios (red, 429, 5xx) hasta [MAX_ATTEMPTS] intentos.
 * - No reintenta 403/PoToken (requiere cambiar de video o extractor), videos sin stream,
 *   errores de extracción ni el opt-in apagado.
 */
object YouTubeRetryPolicy {
    const val MAX_ATTEMPTS = 3

    /** Backoff exponencial corto: 1 s, 2 s, 4 s... (tope 8 s). */
    fun delayMillisForAttempt(attempt: Int): Long {
        val exponent = (attempt - 1).coerceIn(0, 3)
        return 1_000L shl exponent
    }

    fun shouldRetry(failure: YouTubeFailure, attempt: Int): Boolean =
        failure.kind.isRetryable && attempt < MAX_ATTEMPTS

    fun classifyHttp(code: Int): YouTubeFailureKind = when {
        code == 403 -> YouTubeFailureKind.FORBIDDEN
        code == 429 -> YouTubeFailureKind.RATE_LIMITED
        code == 408 -> YouTubeFailureKind.NETWORK
        code in 500..599 -> YouTubeFailureKind.SERVER_ERROR
        else -> YouTubeFailureKind.UNKNOWN
    }

    /**
     * Clasifica una excepción de red/extracción por tipo y mensaje, sin importar clases de
     * NewPipe (así sigue siendo testeable como Kotlin puro).
     */
    fun classifyThrowable(error: Throwable): YouTubeFailure {
        val message = error.message.orEmpty()
        val name = error.javaClass.simpleName
        if (name.contains("NetworkDisabled", ignoreCase = true)) {
            return YouTubeFailure(YouTubeFailureKind.DISABLED, message.ifBlank { null })
        }
        if (error is IOException) {
            return YouTubeFailure(YouTubeFailureKind.NETWORK, message.ifBlank { null })
        }
        val lower = message.lowercase()
        return when {
            name.contains("ReCaptcha", ignoreCase = true) ||
                lower.contains("403") ||
                lower.contains("forbidden") ||
                lower.contains("potoken") ||
                lower.contains("sign in") ||
                lower.contains("not a bot") ->
                YouTubeFailure(YouTubeFailureKind.FORBIDDEN, message.ifBlank { null })
            lower.contains("429") || lower.contains("too many requests") ->
                YouTubeFailure(YouTubeFailureKind.RATE_LIMITED, message.ifBlank { null })
            lower.contains("no audio") || lower.contains("audio stream") ->
                YouTubeFailure(YouTubeFailureKind.NO_STREAM, message.ifBlank { null })
            name.contains("Extraction", ignoreCase = true) ||
                name.contains("Parsing", ignoreCase = true) ||
                name.contains("ContentNotAvailable", ignoreCase = true) ||
                name.contains("AgeRestricted", ignoreCase = true) ||
                name.contains("GeoRestricted", ignoreCase = true) ||
                name.contains("PaidContent", ignoreCase = true) ->
                YouTubeFailure(YouTubeFailureKind.EXTRACTION, message.ifBlank { null })
            else -> YouTubeFailure(YouTubeFailureKind.UNKNOWN, message.ifBlank { null })
        }
    }
}
