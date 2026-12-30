/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import android.content.Context
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Resultado normalizado del análisis: `source` es "llm" o "determinista". */
data class LlmInsight(
    val mood: String,
    val theme: String,
    val title: String,
    val source: String
)

/** Adaptador DJ que delega el modelo en [LlmEngine] y degrada al motor determinista. */
class LlmDjAdapter {
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var llmEngine: LlmEngine? = null
    private val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    suspend fun analyze(letras: String, titulo: String): LlmInsight = withContext(Dispatchers.Default) {
        try {
            val ctx = appContext ?: return@withContext deterministic(letras, titulo)
            if (runCatching { PreferenceUtil.djIaLowRam }.getOrDefault(false)) {
                return@withContext deterministic(letras, titulo)
            }
            val engine = engine(ctx)
            if (!engine.initialize()) return@withContext deterministic(letras, titulo)
            val result = engine.generate(
                prompt = buildPrompt(letras, titulo),
                config = LlmEngine.GenerationConfig(
                    maxTokens = MAX_TOKENS,
                    systemPrompt = SYSTEM_PROMPT
                )
            )
            if (result.finishReason != LlmEngine.FinishReason.COMPLETED) {
                return@withContext deterministic(letras, titulo)
            }
            parseInsight(result.text) ?: deterministic(letras, titulo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            deterministic(letras, titulo)
        } catch (e: UnsatisfiedLinkError) {
            deterministic(letras, titulo)
        } catch (e: Exception) {
            deterministic(letras, titulo)
        }
    }

    suspend fun completeRaw(prompt: String): String? = generateRaw(
        prompt = prompt,
        maxTokens = BLOCK_MAX_TOKENS,
        systemPrompt = BLOCK_NARRATE_SYSTEM_PROMPT
    )

    suspend fun generateRaw(
        prompt: String,
        maxTokens: Int,
        systemPrompt: String? = null
    ): String? = withContext(Dispatchers.Default) {
        try {
            val ctx = appContext ?: return@withContext null
            if (runCatching { PreferenceUtil.djIaLowRam }.getOrDefault(false)) return@withContext null
            val engine = engine(ctx)
            if (!engine.initialize()) return@withContext null
            val result = engine.generate(
                prompt = prompt,
                config = LlmEngine.GenerationConfig(
                    maxTokens = maxTokens,
                    systemPrompt = systemPrompt
                )
            )
            result.text.takeIf { result.finishReason == LlmEngine.FinishReason.COMPLETED }
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: UnsatisfiedLinkError) {
            null
        } catch (e: Exception) {
            null
        }
    }

    fun release() {
        val current = llmEngine
        llmEngine = null
        if (current != null) releaseScope.launch { current.close() }
    }

    fun onBackground() = release()

    fun isModelLoaded(): Boolean = (llmEngine as? NativeLlmEngine)?.isModelLoaded() == true

    fun installedName(context: Context): String? =
        LlmPackManager(context).installedPack()?.name

    private fun engine(context: Context): LlmEngine {
        val current = llmEngine
        if (current != null && current.state != LlmEngine.State.CLOSED) return current
        return NativeLlmEngine(context).also { llmEngine = it }
    }

    private fun buildPrompt(letras: String, titulo: String): String {
        val cleanLyrics = letras.replace(Regex("""\[\d{1,3}:\d{2}(?:\.\d+)?\]"""), " ")
            .take(MAX_LYRICS_CHARS)
        return "Título: ${titulo.take(MAX_TITLE_CHARS)}\nLetra: $cleanLyrics\nJSON:"
    }

    private fun parseInsight(raw: String): LlmInsight? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            val json = JSONObject(raw.substring(start, end + 1))
            LlmInsight(
                mood = json.optString("mood").trim().take(40).ifBlank { "unknown" },
                theme = json.optString("theme").trim().take(60).ifBlank { "sin tema" },
                title = json.optString("title").trim().take(80).ifBlank { "Mix IA" },
                source = "llm"
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun deterministic(letras: String, titulo: String): LlmInsight {
        val base = DjIaEngine.analyzeLyrics(letras)
        val mood = base.mood.name.lowercase()
        val theme = base.keywords.take(3).joinToString(", ").ifBlank { "sin tema" }
        val label = DjIaEngine.detectVersion(titulo).label
        val cleanTitle = titulo.trim().take(MAX_TITLE_CHARS)
        val title = if (cleanTitle.isEmpty()) "Mix del día · $label" else "$cleanTitle · $label"
        return LlmInsight(mood, theme, title, "determinista")
    }

    private companion object {
        const val SYSTEM_PROMPT =
            "Eres un clasificador musical. Respondé SOLO JSON válido, sin explicaciones: " +
                "{\"mood\":\"feliz|triste|calmo|energico|intenso|romantico\"," +
                "\"theme\":\"2 palabras\",\"title\":\"hasta 5 palabras\"}."
        const val MAX_TOKENS = 96
        const val MAX_LYRICS_CHARS = 1200
        const val MAX_TITLE_CHARS = 120
        const val BLOCK_NARRATE_SYSTEM_PROMPT =
            "Eres un DJ. Respondé SOLO una línea: TÍTULO | JUSTIFICACIÓN. Sin explicaciones."
        const val BLOCK_MAX_TOKENS = 48
    }
}
