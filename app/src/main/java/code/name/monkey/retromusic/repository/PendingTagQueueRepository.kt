/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.repository

import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.logE
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Candidato guardado por el reintento en segundo plano; todavía requiere revisión del usuario. */
data class PendingTagReviewCandidate(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val score: Float = 0f,
    val source: String = ""
)

/** Una canción que quedó sin coincidencia y puede revisarse más tarde en el editor de tags. */
data class PendingTagItem(
    val songId: Long,
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val queuedAt: Long,
    val lastError: String? = null,
    val durationSeconds: Int? = null,
    val attemptCount: Int = 0,
    val nextAttemptAt: Long = 0L,
    val reviewCandidate: PendingTagReviewCandidate? = null,
    val awaitingReview: Boolean = false
) {
    companion object {
        fun from(song: Song, error: String? = null): PendingTagItem = PendingTagItem(
            songId = song.id,
            path = song.data,
            title = song.title,
            artist = song.artistName,
            album = song.albumName,
            queuedAt = System.currentTimeMillis(),
            lastError = error,
            durationSeconds = song.duration.takeIf { it > 0 }?.div(1000L)?.toInt()
        )
    }
}

/**
 * C5 — Cola persistente de etiquetas pendientes.
 *
 * Usa JSON atómico en `filesDir`, como la cola de scrobbling: no agrega una migración Room
 * para una lista pequeña y efímera. La escritura tmp + rename evita dejar un archivo parcial.
 * La cola se guarda en storage privado de la app y no contiene credenciales.
 *
 * La UI debe excluir archivos del baúl antes de encolar; esta clase solo persiste metadatos.
 */
class PendingTagQueueRepository(context: Context) {

    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)
    private val mutex = Mutex()
    private val gson = Gson()
    private var items: MutableList<PendingTagItem>? = null

    /** Encola o actualiza el error de una canción. Devuelve false si ya estaba en cola. */
    suspend fun enqueue(item: PendingTagItem): Boolean = withContext(Dispatchers.IO) {
        if (isVaultItem(item)) return@withContext false
        mutex.withLock {
            val current = loadLocked()
            val index = current.indexOfFirst { it.songId == item.songId }
            if (index >= 0) {
                val previous = current[index]
                current[index] = item.copy(
                    queuedAt = previous.queuedAt,
                    attemptCount = previous.attemptCount,
                    nextAttemptAt = previous.nextAttemptAt,
                    durationSeconds = item.durationSeconds ?: previous.durationSeconds
                )
                saveLocked(current)
                return@withLock false
            }
            current.add(item)
            enforceCapLocked(current)
            saveLocked(current)
            true
        }
    }

    suspend fun remove(songId: Long): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = loadLocked()
            val removed = current.removeAll { it.songId == songId }
            if (removed) saveLocked(current)
            removed
        }
    }

    suspend fun recordFailure(
        songId: Long,
        error: String?,
        now: Long = System.currentTimeMillis()
    ): PendingTagItem? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = loadLocked()
            val index = current.indexOfFirst { it.songId == songId }
            if (index < 0) return@withLock null
            val previous = current[index]
            val attempt = previous.attemptCount.coerceAtLeast(0) + 1
            val updated = previous.copy(
                lastError = error,
                attemptCount = attempt,
                nextAttemptAt = now + PendingTagRetryPolicy.backoffDelayMs(attempt),
                reviewCandidate = null,
                awaitingReview = false
            )
            current[index] = updated
            saveLocked(current)
            updated
        }
    }

    suspend fun resetBackoff(songId: Long): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = loadLocked()
            val index = current.indexOfFirst { it.songId == songId }
            if (index < 0) return@withLock false
            current[index] = current[index].copy(
                nextAttemptAt = 0L,
                reviewCandidate = null,
                awaitingReview = false
            )
            saveLocked(current)
            true
        }
    }

    /** Marca un candidato encontrado en segundo plano como pendiente de revisión manual. */
    suspend fun markReviewReady(
        songId: Long,
        candidate: PendingTagReviewCandidate,
        error: String? = null
    ): PendingTagItem? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = loadLocked()
            val index = current.indexOfFirst { it.songId == songId }
            if (index < 0) return@withLock null
            val updated = current[index].copy(
                reviewCandidate = candidate,
                awaitingReview = true,
                nextAttemptAt = Long.MAX_VALUE,
                lastError = error
            )
            current[index] = updated
            saveLocked(current)
            updated
        }
    }

    suspend fun dueSnapshot(now: Long = System.currentTimeMillis()): List<PendingTagItem> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                loadLocked()
                    .filter { !it.awaitingReview && it.nextAttemptAt <= now }
                    .sortedBy { it.queuedAt }
            }
        }

    /**
     * C5 — Procesa items vencidos de la cola de etiquetas pendientes.
     *
     * Para cada item vencido,invoca [retryBlock] para intentar re-identificar la canción.
     * Si el bloque retorna true (éxito), el item se remueve de la cola.
     * Si retorna false (falló), se incrementa attemptCount y se reprograma nextAttemptAt
     * con backoff exponencial.
     *
     * @param retryBlock Bloque que recibe el [PendingTagItem] y retorna true si el reintento
     *                   fue exitoso. Se ejecuta en Dispatchers.IO.
     * @return Número de items procesados.
     */
    suspend fun processDueItems(
        retryBlock: suspend (PendingTagItem) -> Boolean
    ): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val dueItems = dueSnapshot(now)
        var processed = 0
        for (item in dueItems) {
            val success = try {
                retryBlock(item)
            } catch (e: Exception) {
                false
            }
            if (success) {
                remove(item.songId)
            } else {
                recordFailure(item.songId, "Reintento automático fallido")
            }
            processed++
        }
        processed
    }

    suspend fun snapshot(): List<PendingTagItem> = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked().sortedBy { it.queuedAt } }
    }

    suspend fun count(): Int = withContext(Dispatchers.IO) {
        mutex.withLock { loadLocked().size }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = loadLocked()
            current.clear()
            saveLocked(current)
        }
    }

    private fun loadLocked(): MutableList<PendingTagItem> {
        items?.let { return it }
        val loaded: MutableList<PendingTagItem> = try {
            if (!file.exists()) {
                mutableListOf<PendingTagItem>()
            } else {
                val parsed: MutableList<PendingTagItem>? = gson.fromJson(
                    file.readText(),
                    object : TypeToken<MutableList<PendingTagItem>>() {}.type
                )
                parsed ?: mutableListOf()
            }
        } catch (e: Exception) {
            logE("pending tags queue ilegible, se reinicia (${e.javaClass.simpleName})")
            mutableListOf<PendingTagItem>()
        }
        val sanitized = loaded.filterNot(::isVaultItem).toMutableList()
        if (sanitized.size != loaded.size) saveLocked(sanitized)
        items = sanitized
        return sanitized
    }

    private fun isVaultItem(item: PendingTagItem): Boolean =
        VaultSong.isVaultId(item.songId) || VaultCryptoStore.isVaultPath(appContext, item.path)

    private fun saveLocked(current: List<PendingTagItem>) {
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(gson.toJson(current))
            if (!tmp.renameTo(file)) {
                file.writeText(gson.toJson(current))
                tmp.delete()
            }
        } catch (e: Exception) {
            logE("no se pudo persistir la cola de tags pendientes (${e.javaClass.simpleName})")
        }
    }

    private fun enforceCapLocked(current: MutableList<PendingTagItem>) {
        if (current.size <= MAX_ITEMS) return
        current.sortBy { it.queuedAt }
        while (current.size > MAX_ITEMS) {
            current.removeAt(0)
        }
    }

    private companion object {
        const val FILE_NAME = "pending_tags.json"
        const val MAX_ITEMS = 500
    }
}
