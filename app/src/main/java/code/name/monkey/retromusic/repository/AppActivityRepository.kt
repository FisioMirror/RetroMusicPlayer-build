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
    MODEL_DOWNLOAD_FAILED
}

data class AppActivityEntry(
    val id: String,
    val kind: AppActivityKind,
    val createdAt: Long,
    val read: Boolean
)

/**
 * Local, bounded activity history. Entries store only a fixed event kind and timestamp;
 * user metadata, file paths, and vault details are never persisted here.
 */
class AppActivityRepository(context: Context) {
    private val file = AtomicFile(
        java.io.File(context.applicationContext.filesDir, ACTIVITY_FILE)
    )
    private val mutex = Mutex()

    suspend fun record(kind: AppActivityKind): AppActivityEntry = withContext(Dispatchers.IO) {
        mutex.withLock {
            val entry = AppActivityEntry(
                id = UUID.randomUUID().toString(),
                kind = kind,
                createdAt = System.currentTimeMillis(),
                read = false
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
                AppActivityEntry(
                    id = id,
                    kind = kind,
                    createdAt = createdAt,
                    read = item.optBoolean("read", false)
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
                put(
                    JSONObject()
                        .put("id", entry.id)
                        .put("kind", entry.kind.name)
                        .put("created_at", entry.createdAt)
                        .put("read", entry.read)
                )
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
