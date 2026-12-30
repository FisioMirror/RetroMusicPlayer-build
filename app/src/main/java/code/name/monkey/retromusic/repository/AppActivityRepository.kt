/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.repository

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class AppActivityKind {
    DJ_ANALYSIS_COMPLETED,
    DJ_ANALYSIS_FAILED,
    METADATA_SUGGESTION_READY,
    ENRICHMENT_FAILED,
    ENRICHMENT_NO_MATCH,
    ARTIST_MISMATCH_SUGGESTED,
    MODEL_DOWNLOAD_COMPLETED,
    MODEL_DOWNLOAD_FAILED,
    TASK_COMPLETED,
    TASK_FAILED,
    TASK_CANCELLED
}

/**
 * Entrada de actividad de la aplicación.
 *
 * [title] y [detail] son etiquetas genéricas de la operación (título y detalle contextuales)
 * para mostrar en la bandeja de actividad. Nunca se persisten rutas de archivo, títulos de
 * canciones, artistas ni metadata de usuario. Ambos son nulos para entradas grabadas con la
 * firma histórica [record(kind)] o para entradas viejas del JSON; en ese caso el display hace
 * fallback por [AppActivityKind].
 */
data class AppActivityEntry(
    val id: String,
    val kind: AppActivityKind,
    val createdAt: Long,
    val read: Boolean,
    val title: String? = null,
    val detail: String? = null
)

/**
 * Local, bounded activity history. Las entradas guardan el tipo de evento, marca de tiempo y
 * etiquetas genéricas de visualización (título/detalle). Nunca se persisten rutas de archivo,
 * títulos de canciones, artistas ni metadata de usuario.
 */
class AppActivityRepository(context: Context) {
    private val file = AtomicFile(
        java.io.File(context.applicationContext.filesDir, ACTIVITY_FILE)
    )
    private val mutex = Mutex()

    suspend fun record(kind: AppActivityKind): AppActivityEntry = record(kind, null, null)

    suspend fun record(
        kind: AppActivityKind,
        title: String?,
        detail: String?,
    ): AppActivityEntry = withContext(Dispatchers.IO) {
        mutex.withLock {
            val entry = AppActivityEntry(
                id = UUID.randomUUID().toString(),
                kind = kind,
                createdAt = System.currentTimeMillis(),
                read = false,
                title = title,
                detail = detail
            )
            write((listOf(entry) + readEntries()).take(MAX_ENTRIES))
            entry
        }
    }

    suspend fun entries(): List<AppActivityEntry> = withContext(Dispatchers.IO) {
        mutex.withLock { readEntries() }
    }

    suspend fun markAllRead() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val entries = readEntries()
            if (entries.any { !it.read }) write(entries.map { it.copy(read = true) })
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock { file.delete() }
    }

    private fun readEntries(): List<AppActivityEntry> {
        try {
            val json = file.openRead().use { input ->
                JSONArray(String(input.readBytes(), StandardCharsets.UTF_8))
            }
            return (0 until json.length()).mapNotNull { index ->
                val item = json.optJSONObject(index) ?: return@mapNotNull null
                val kind = AppActivityKind.values().firstOrNull {
                    it.name == item.optString("kind")
                } ?: return@mapNotNull null
                val id = item.optString("id").takeIf(String::isNotBlank)
                    ?: return@mapNotNull null
                val createdAt = item.optLong("created_at", -1L)
                    .takeIf { it > 0L }
                    ?: return@mapNotNull null
                // Entradas viejas del JSON no tienen "title"/"detail": se leen como nulos
                // y el display resuelve el fallback por [kind].
                val title = item.optString("title").takeIf(String::isNotBlank)
                val detail = item.optString("detail").takeIf(String::isNotBlank)
                AppActivityEntry(
                    id = id,
                    kind = kind,
                    createdAt = createdAt,
                    read = item.optBoolean("read", false),
                    title = title,
                    detail = detail
                )
            }.sortedByDescending(AppActivityEntry::createdAt).take(MAX_ENTRIES)
        } catch (e: FileNotFoundException) {
            return emptyList()
        } catch (e: JSONException) {
            throw IOException("The in-app activity history is invalid.", e)
        }
    }

    private fun write(entries: List<AppActivityEntry>) {
        val json = JSONArray().apply {
            entries.forEach { entry ->
                val obj = JSONObject()
                    .put("id", entry.id)
                    .put("kind", entry.kind.name)
                    .put("created_at", entry.createdAt)
                    .put("read", entry.read)
                entry.title?.let { obj.put("title", it) }
                entry.detail?.let { obj.put("detail", it) }
                put(obj)
            }
        }
        var output: java.io.FileOutputStream? = null
        try {
            output = file.startWrite()
            output.write(json.toString().toByteArray(StandardCharsets.UTF_8))
            output.fd.sync()
            file.finishWrite(output)
        } catch (e: Exception) {
            output?.let(file::failWrite)
            throw e
        }
    }

    private companion object {
        const val ACTIVITY_FILE = "app_activity.json"
        const val MAX_ENTRIES = 100
    }
}
