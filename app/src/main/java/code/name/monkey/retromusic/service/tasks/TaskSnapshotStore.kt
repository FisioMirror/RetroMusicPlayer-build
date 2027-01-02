/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tasks

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.charset.StandardCharsets

class TaskSnapshotStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, FILE_NAME))

    suspend fun read(): List<TaskInfo> = readSnapshots()

    suspend fun write(tasks: List<TaskInfo>) {
        writeSnapshots(tasks.take(MAX_ENTRIES))
    }

    suspend fun clear() {
        file.delete()
    }

    private fun readSnapshots(): List<TaskInfo> {
        try {
            val json = file.openRead().use { input ->
                JSONArray(String(input.readBytes(), StandardCharsets.UTF_8))
            }
            return (0 until json.length()).mapNotNull { index ->
                val item = json.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                if (id.length > MAX_ID_CHARS || id.any { !it.isLetterOrDigit() && it != '-' && it != '_' }) {
                    return@mapNotNull null
                }
                val kind = TaskKind.values().firstOrNull { it.name == item.optString("kind") }
                    ?: return@mapNotNull null
                val state = TaskState.values().firstOrNull { it.name == item.optString("state") }
                    ?: return@mapNotNull null
                val createdAt = item.optLong("created_at", -1L).takeIf { it > 0L }
                    ?: return@mapNotNull null
                val progress = if (item.has("progress") && !item.isNull("progress")) {
                    item.optDouble("progress", Double.NaN).takeIf { it.isFinite() }?.toFloat()
                        ?.coerceIn(0f, 1f)
                } else null
                TaskInfo(
                    id = id,
                    kind = kind,
                    title = "",
                    detail = "",
                    state = state,
                    progress = progress,
                    canPause = false,
                    canCancel = false,
                    createdAt = createdAt,
                    finishedAt = item.optLong("finished_at", -1L).takeIf { it > 0L },
                    error = null
                )
            }.sortedByDescending(TaskInfo::createdAt).take(MAX_ENTRIES)
        } catch (_: FileNotFoundException) {
            return emptyList()
        } catch (e: JSONException) {
            throw IOException("The task history is invalid.", e)
        }
    }

    private fun writeSnapshots(tasks: List<TaskInfo>) {
        val json = JSONArray()
        tasks.forEach { task ->
            json.put(
                JSONObject()
                    .put("id", task.id)
                    .put("kind", task.kind.name)
                    .put("state", task.state.name)
                    .put("created_at", task.createdAt)
                    .apply {
                        task.progress?.let { put("progress", it.toDouble()) }
                        task.finishedAt?.let { put("finished_at", it) }
                    }
            )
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
        const val FILE_NAME = "task_history.json"
        const val MAX_ENTRIES = 80
        const val MAX_ID_CHARS = 100
    }
}
