package code.name.monkey.retromusic.lyrics.provider

import java.security.MessageDigest

/**
 * B6 — Traductor de letras LRC con preservación de timestamps.
 *
 * Toma una letra en formato LRC (`[mm:ss.SSS]texto`) y produce una versión traducida
 * manteniendo los mismos timestamps línea por línea.
 *
 * Diseño:
 *  - [TranslatorEngine] es una interfaz inyectable: el motor real (LLM local, API, etc.)
 *    se provee desde el exterior. Por defecto se usa [PassthroughEngine] que devuelve
 *    el texto original (útil para prueba de integración y como fallback).
 *  - Cache en memoria por `sha256(letra) + targetLang + engineId`.
 *  - Nunca lanza excepciones: errores de traducción → texto original.
 *  - Respetuoso con baja RAM: cache con tamaño máximo y eviction simple.
 *
 * Regla de privacidad: la letra se procesa localmente; ningún texto sale del dispositivo
 * salvo que el [TranslatorEngine] inyectado lo haga explícitamente (decisión del caller).
 */
object LyricsTranslator {

    /** Motor de traducción inyectable. */
    fun interface TranslatorEngine {
        /**
         * Traduce un bloque de texto (varias líneas) al idioma destino.
         * Debe devolver el mismo número de líneas que recibe.
         */
        fun translate(text: String, targetLang: String): String
        val id: String get() = "default"
        val lastError: String? get() = null
    }

    /** Motor passthrough: devuelve el texto original sin modificar. */
    object PassthroughEngine : TranslatorEngine {
        override fun translate(text: String, targetLang: String): String = text
        override val id: String = "passthrough"
    }

    /** Entrada de caché. */
    private data class CacheEntry(val translated: String, val timestamp: Long)

    /** Cache en memoria con tamaño máximo. */
    private const val MAX_CACHE_ENTRIES = 50
    private const val CACHE_TTL_MS = 30 * 60 * 1000L // 30 minutos
    private val cache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    /**
     * Traduce una letra LRC completa preservando timestamps.
     *
     * @param lrc Letra en formato LRC (`[mm:ss.SSS]texto` por línea).
     * @param targetLang Código de idioma destino (ej: "es", "en", "fr").
     * @param engine Motor de traducción (default: passthrough).
     * @return Letra LRC traducida, o el original si hay error.
     */
    fun translateLrc(
        lrc: String,
        targetLang: String,
        engine: TranslatorEngine = PassthroughEngine
    ): String {
        if (lrc.isBlank()) return lrc
        if (targetLang.isBlank()) return lrc

        val cacheKey = buildCacheKey(lrc, targetLang, engine.id)
        val cached = cache[cacheKey]
        if (cached != null && System.currentTimeMillis() - cached.timestamp < CACHE_TTL_MS) {
            return cached.translated
        }

        var failed = false
        val result = try {
            translateLrcInternal(lrc, targetLang, engine)
        } catch (_: Throwable) {
            failed = true
            lrc // fallback: devolver original
        }

        if (!failed && engine.lastError == null) {
            cache[cacheKey] = CacheEntry(result, System.currentTimeMillis())
        }
        return result
    }

    /**
     * Traduce una letra plana (sin timestamps) preservando el número de líneas.
     */
    fun translatePlain(
        plain: String,
        targetLang: String,
        engine: TranslatorEngine = PassthroughEngine
    ): String {
        if (plain.isBlank()) return plain
        if (targetLang.isBlank()) return plain

        val cacheKey = buildCacheKey("plain:$plain", targetLang, engine.id)
        val cached = cache[cacheKey]
        if (cached != null && System.currentTimeMillis() - cached.timestamp < CACHE_TTL_MS) {
            return cached.translated
        }

        var failed = false
        val result = try {
            translatePlainInternal(plain, targetLang, engine)
        } catch (_: Throwable) {
            failed = true
            plain
        }

        if (!failed && engine.lastError == null) {
            cache[cacheKey] = CacheEntry(result, System.currentTimeMillis())
        }
        return result
    }

    /** Limpia toda la caché. */
    fun clearCache() = cache.clear()

    // ── Implementaciones internas ─────────────────────────────────────────────

    private fun translateLrcInternal(lrc: String, targetLang: String, engine: TranslatorEngine): String {
        val lines = lrc.lines()
        val timestampedLines = mutableListOf<Pair<String, String>>() // (timestamp, text)
        val nonTimestampedIndices = mutableListOf<Int>()

        for ((index, line) in lines.withIndex()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[")) {
                val closeIdx = trimmed.indexOf(']')
                if (closeIdx > 0) {
                    val timestamp = trimmed.substring(0, closeIdx + 1)
                    val text = trimmed.substring(closeIdx + 1).trim()
                    timestampedLines.add(timestamp to text)
                    continue
                }
            }
            nonTimestampedIndices.add(index)
            timestampedLines.add("" to line)
        }

        // Extraer solo el texto para traducir (líneas con timestamp)
        val textsToTranslate = timestampedLines
            .filter { it.first.isNotEmpty() && it.second.isNotBlank() }
            .joinToString("\n") { it.second }

        if (textsToTranslate.isBlank()) return lrc

        val translatedBlock = engine.translate(textsToTranslate, targetLang)
        val translatedLines = translatedBlock.lines()

        // Reconstruir: misma cantidad de líneas, timestamps originales
        val result = StringBuilder()
        var translatedIdx = 0
        for ((index, line) in lines.withIndex()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[") && trimmed.indexOf(']') > 0) {
                val closeIdx = trimmed.indexOf(']')
                val timestamp = trimmed.substring(0, closeIdx + 1)
                val originalText = trimmed.substring(closeIdx + 1).trim()
                val newText = if (originalText.isNotBlank() && translatedIdx < translatedLines.size) {
                    translatedLines[translatedIdx++]
                } else {
                    originalText
                }
                result.append(timestamp).append(newText)
            } else {
                result.append(line)
            }
            if (index < lines.lastIndex) result.append("\n")
        }
        return result.toString()
    }

    private fun translatePlainInternal(plain: String, targetLang: String, engine: TranslatorEngine): String {
        val lines = plain.lines()
        val nonEmptyLines = lines.filter { it.isNotBlank() }
        if (nonEmptyLines.isEmpty()) return plain

        val translatedBlock = engine.translate(nonEmptyLines.joinToString("\n"), targetLang)
        val translatedLines = translatedBlock.lines()

        // Reconstruir preservando líneas vacías
        val result = StringBuilder()
        var translatedIdx = 0
        for ((index, line) in lines.withIndex()) {
            if (line.isBlank()) {
                result.append(line)
            } else if (translatedIdx < translatedLines.size) {
                result.append(translatedLines[translatedIdx++])
            } else {
                result.append(line)
            }
            if (index < lines.lastIndex) result.append("\n")
        }
        return result.toString()
    }

    private fun buildCacheKey(content: String, targetLang: String, engineId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest("$content|$targetLang|$engineId".toByteArray())
        return hash.joinToString("") { "%02x".format(it) }
    }
}
