/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.lyrics.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class LocalLyricsTranslationEngine(
    private val generator: suspend (prompt: String, maxTokens: Int, systemPrompt: String?) -> String?
) : LyricsTranslator.TranslatorEngine {

    override val id: String = "local-gguf-v1"

    @Volatile
    override var lastError: String? = null
        private set

    override fun translate(text: String, targetLang: String): String {
        lastError = null
        if (targetLang.isBlank()) return text
        return try {
            val translated = runBlocking {
                generator(buildPrompt(text, targetLang), MAX_TOKENS, SYSTEM_PROMPT)
            }
            if (translated.isNullOrBlank()) {
                return fail("No hay un modelo GGUF local disponible o no pudo generar la traducción.", text)
            }
            val cleaned = translated.trim()
            if (cleaned.lines().size != text.lines().size) {
                return fail("El modelo local no respetó el número de líneas; no se guardó la traducción.", text)
            }
            cleaned
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail("No se pudo completar la traducción offline (${e.javaClass.simpleName}).", text)
        }
    }

    private fun buildPrompt(text: String, targetLang: String): String =
        "Idioma destino: $targetLang\n" +
            "Traducí la letra siguiente conservando exactamente el mismo número de líneas. " +
            "Respondé solamente la letra traducida, sin introducciones ni explicaciones.\n" +
            "Letra:\n$text"

    private fun fail(message: String, original: String): String {
        lastError = message
        return original
    }

    private companion object {
        const val MAX_TOKENS = 2048
        const val SYSTEM_PROMPT =
            "Sos un traductor de letras. Conservá timestamps, signos y número de líneas. " +
                "No agregues comentarios."
    }
}
