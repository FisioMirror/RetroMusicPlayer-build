package code.name.monkey.retromusic.service.djia

/**
 * DJ-LLM — Interfaz de motor LLM para desacoplar [LlmDjAdapter].
 *
 * Define el contrato que cualquier implementación de LLM debe cumplir para ser usada
 * por el asistente DJ. Permite intercambiar entre:
 *  - LLM local (GGUF con llama-android)
 *  - LLM remoto (API cloud)
 *  - Mock para tests
 *
 * Reglas:
 *  - 100% puro: sin imports de Android, sin red en la interfaz.
 *  - Las implementaciones deben ser thread-safe.
 *  - Deben respetar cancelación cooperativa.
 *  - Deben liberar recursos (modelo, conexiones) al cerrar.
 */
interface LlmEngine {

    /** Estado del motor. */
    enum class State { IDLE, LOADING, READY, BUSY, ERROR, CLOSED }

    /** Resultado de una generación. */
    data class GenerationResult(
        val text: String,
        val finishReason: FinishReason,
        val tokensUsed: Int = 0,
        val latencyMs: Long = 0L
    )

    enum class FinishReason {
        COMPLETED,      // Generación completa
        MAX_TOKENS,     // Alcanzó el límite de tokens
        CANCELLED,      // Cancelado por el caller
        ERROR           // Error durante la generación
    }

    /** Configuración de generación. */
    data class GenerationConfig(
        val temperature: Float = 0.7f,
        val maxTokens: Int = 256,
        val topP: Float = 0.9f,
        val topK: Int = 40,
        val stopSequences: List<String> = emptyList(),
        val systemPrompt: String? = null
    )

    /** Estado actual del motor. */
    val state: State

    /** Nombre legible del motor (ej: "Qwen3.5-0.8B", "MockEngine"). */
    val engineName: String

    /**
     * Inicializa/carga el motor. Idempotente: si ya está cargado, no hace nada.
     *
     * @return true si el motor quedó listo, false si falló.
     */
    suspend fun initialize(): Boolean

    /**
     * Genera texto a partir de un prompt.
     *
     * @param prompt Prompt de entrada.
     * @param config Configuración de generación.
     * @return Resultado de la generación.
     */
    suspend fun generate(prompt: String, config: GenerationConfig = GenerationConfig()): GenerationResult

    /**
     * Genera texto estructurado (JSON) a partir de un prompt.
     *
     * @param prompt Prompt que describe el schema JSON esperado.
     * @param config Configuración de generación.
     * @return Texto JSON generado, o null si falló.
     */
    suspend fun generateJson(
        prompt: String,
        config: GenerationConfig = GenerationConfig()
    ): String?

    /**
     * Libera los recursos del motor (modelo, memoria, conexiones).
     * Después de cerrar, el motor no debe usarse.
     */
    suspend fun close()

    /** Motor mock para tests: devuelve respuestas predeterminadas. */
    class MockEngine(
        override val engineName: String = "MockEngine",
        private val responses: Map<String, String> = emptyMap(),
        private val defaultResponse: String = "Mock response"
    ) : LlmEngine {
        override var state: State = State.IDLE
            private set

        override suspend fun initialize(): Boolean {
            state = State.READY
            return true
        }

        override suspend fun generate(
            prompt: String,
            config: GenerationConfig
        ): GenerationResult {
            state = State.BUSY
            val response = responses.entries.firstOrNull { prompt.contains(it.key) }?.value
                ?: defaultResponse
            state = State.READY
            return GenerationResult(
                text = response,
                finishReason = FinishReason.COMPLETED,
                tokensUsed = response.split(" ").size,
                latencyMs = 10L
            )
        }

        override suspend fun generateJson(
            prompt: String,
            config: GenerationConfig
        ): String? = generate(prompt, config).text

        override suspend fun close() {
            state = State.CLOSED
        }
    }
}
