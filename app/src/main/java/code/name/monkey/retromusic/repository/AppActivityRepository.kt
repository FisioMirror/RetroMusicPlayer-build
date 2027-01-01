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
    TASK_CANCELLED,
    BACKUP_COMPLETED,
    BACKUP_FAILED,
    SCROBBLE_SENT,
    SCROBBLE_FAILED
}

/** Categoría visible en las preferencias de la bandeja de actividad (UX1). */
enum class AppActivityCategory {
    BACKUP,
    SCROBBLING,
    DJ_ANALYSIS,
    METADATA,
    MODELS,
    TASKS
}

/** Agrupa cada tipo de evento en una categoría configurable por el usuario. */
fun AppActivityKind.category(): AppActivityCategory = when (this) {
    AppActivityKind.BACKUP_COMPLETED,
    AppActivityKind.BACKUP_FAILED -> AppActivityCategory.BACKUP
    AppActivityKind.SCROBBLE_SENT,
    AppActivityKind.SCROBBLE_FAILED -> AppActivityCategory.SCROBBLING
    AppActivityKind.DJ_ANALYSIS_COMPLETED,
    AppActivityKind.DJ_ANALYSIS_FAILED -> AppActivityCategory.DJ_ANALYSIS
    AppActivityKind.METADATA_SUGGESTION_READY,
    AppActivityKind.ENRICHMENT_FAILED,
    AppActivityKind.ENRICHMENT_NO_MATCH,
    AppActivityKind.ARTIST_MISMATCH_SUGGESTED -> AppActivityCategory.METADATA
    AppActivityKind.MODEL_DOWNLOAD_COMPLETED,
    AppActivityKind.MODEL_DOWNLOAD_FAILED -> AppActivityCategory.MODELS
    AppActivityKind.TASK_COMPLETED,
    AppActivityKind.TASK_FAILED,
    AppActivityKind.TASK_CANCELLED -> AppActivityCategory.TASKS
}

/**
 * Preferencias por categoría de la bandeja (UX1). Se guardan en SharedPreferences propio
 * (`app_activity_prefs`), separado del archivo de historial. Por defecto todas están activas.
 */
class AppActivityPreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(category: AppActivityCategory): Boolean =
        prefs.getBoolean(key(category), true)

    fun setEnabled(category: AppActivityCategory, enabled: Boolean) {
        prefs.edit().putBoolean(key(category), enabled).apply()
    }

    private fun key(category: AppActivityCategory): String = "category_${category.name.lowercase()}"

    private companion object {
        const val PREFS_NAME = "app_activity_prefs"
    }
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
    private val preferences = AppActivityPreferences(context)
    private val mutex = Mutex()

    fun isCategoryEnabled(category: AppActivityCategory): Boolean =
        preferences.isEnabled(category)

    fun setCategoryEnabled(category: AppActivityCategory, enabled: Boolean) {
        preferences.setEnabled(category, enabled)
    }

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
            // UX1: si la categoría está desactivada no se persiste nada (ni historial viejo).
            if (preferences.isEnabled(kind.category())) {
                write((listOf(entry) + readEntries()).take(MAX_ENTRIES))
            }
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

    /** Marca una sola entrada como leída o no leída (deslizar / tocar en la bandeja). */
    suspend fun setRead(id: String, read: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = readEntries()
            if (all.any { it.id == id && it.read != read }) {
                write(all.map { if (it.id == id) it.copy(read = read) else it })
            }
        }
    }

    /** Elimina una entrada; devuelve la eliminada para poder deshacer. */
    suspend fun delete(id: String): AppActivityEntry? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = readEntries()
            val removed = all.firstOrNull { it.id == id } ?: return@withLock null
            write(all.filterNot { it.id == id })
            removed
        }
    }

    /** Vuelve a insertar una entrada eliminada (acción "Deshacer"). */
    suspend fun restore(entry: AppActivityEntry) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = readEntries()
            if (all.none { it.id == entry.id }) {
                write((all + entry).sortedByDescending(AppActivityEntry::createdAt))
            }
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
            }.filter { preferences.isEnabled(it.kind.category()) }
                .sortedByDescending(AppActivityEntry::createdAt)
                .take(MAX_ENTRIES)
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
