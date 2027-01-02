/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import android.app.ActivityManager
import android.content.Context
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Implementación local GGUF de [LlmEngine]; el adaptador no carga modelos directamente. */
class NativeLlmEngine(context: Context) : LlmEngine {
    private val appContext = context.applicationContext
    private val packManager = LlmPackManager(appContext)
    private val runtimeGate = LlmRuntimeGate(appContext)
    private val operationMutex = Mutex()

    @Volatile
    private var model: LlamaModel? = null
    @Volatile
    private var loadedPath: String? = null

    override var state: LlmEngine.State = LlmEngine.State.IDLE
        private set

    override val engineName: String
        get() = loadedPath?.let(::File)?.name ?: "GGUF"

    override suspend fun initialize(): Boolean = operationMutex.withLock { initializeInternal() }

    private suspend fun initializeInternal(): Boolean {
        if (state == LlmEngine.State.READY || state == LlmEngine.State.BUSY) return true
        if (state == LlmEngine.State.CLOSED || !runtimeGate.isAllowed()) {
            state = LlmEngine.State.ERROR
            return false
        }
        val ram = freeRamBytes()
        val primary = when {
            ram >= MIN_RAM_PRIMARY_BYTES -> packManager.installedPack()
            ram >= MIN_RAM_PLAN_B_BYTES -> packManager.installedFallbackPack()
            else -> null
        } ?: return false

        state = LlmEngine.State.LOADING
        var loaded = loadOrReuse(primary)
        if (loaded == null && primary.name != LlmPackConfig.FALLBACK_FILE &&
            ram >= MIN_RAM_PLAN_B_BYTES
        ) {
            packManager.installedFallbackPack()?.let { loaded = loadOrReuse(it) }
        }
        if (loaded == null) {
            state = LlmEngine.State.ERROR
            return false
        }
        state = LlmEngine.State.READY
        return true
    }

    override suspend fun generate(
        prompt: String,
        config: LlmEngine.GenerationConfig
    ): LlmEngine.GenerationResult = operationMutex.withLock {
        if (state == LlmEngine.State.CLOSED || !runtimeGate.isAllowed()) {
            state = LlmEngine.State.ERROR
            return@withLock errorResult()
        }
        if (state != LlmEngine.State.READY && !initializeInternal()) return@withLock errorResult()
        currentCoroutineContext().ensureActive()
        val active = model ?: return@withLock errorResult()
        val started = System.currentTimeMillis()
        state = LlmEngine.State.BUSY
        try {
            val result = Llama.complete(
                model = active,
                prompt = prompt,
                systemPrompt = config.systemPrompt.orEmpty(),
                maxTokens = config.maxTokens
            )
            currentCoroutineContext().ensureActive()
            state = LlmEngine.State.READY
            LlmEngine.GenerationResult(
                text = result.text,
                finishReason = LlmEngine.FinishReason.COMPLETED,
                tokensUsed = result.text.split(Regex("\\s+")).count { it.isNotBlank() },
                latencyMs = System.currentTimeMillis() - started
            )
        } catch (e: CancellationException) {
            state = LlmEngine.State.READY
            throw e
        } catch (e: OutOfMemoryError) {
            releaseModel()
            state = LlmEngine.State.ERROR
            errorResult()
        } catch (e: UnsatisfiedLinkError) {
            releaseModel()
            state = LlmEngine.State.ERROR
            errorResult()
        } catch (e: Exception) {
            state = LlmEngine.State.ERROR
            errorResult()
        }
    }

    override suspend fun generateJson(
        prompt: String,
        config: LlmEngine.GenerationConfig
    ): String? {
        val result = generate(prompt, config)
        return result.text.takeIf { result.finishReason == LlmEngine.FinishReason.COMPLETED }
    }

    override suspend fun close() = operationMutex.withLock {
        releaseModel()
        state = LlmEngine.State.CLOSED
    }

    fun isModelLoaded(): Boolean = model != null

    private suspend fun loadOrReuse(pack: File): LlamaModel? {
        val current = model
        if (current != null && loadedPath == pack.path) return current
        releaseModel()
        return try {
            val config = LlamaConfig(contextSize = 1024, threads = 4)
            val fresh = Llama.loadModel(modelPath = pack.path, config = config)
            model = fresh
            loadedPath = pack.path
            fresh
        } catch (e: UnsatisfiedLinkError) {
            null
        } catch (e: OutOfMemoryError) {
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun releaseModel() {
        model?.let { loaded -> runCatching { Llama.releaseModel(loaded) } }
        model = null
        loadedPath = null
    }

    private fun freeRamBytes(): Long = try {
        val manager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (manager == null) {
            0L
        } else {
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            if (info.lowMemory) 0L else info.availMem
        }
    } catch (e: Exception) {
        0L
    }

    private fun errorResult() = LlmEngine.GenerationResult(
        text = "",
        finishReason = LlmEngine.FinishReason.ERROR
    )

    private companion object {
        const val MIN_RAM_PRIMARY_BYTES = 2500L * 1024L * 1024L
        const val MIN_RAM_PLAN_B_BYTES = 1200L * 1024L * 1024L
    }
}
