package code.name.monkey.retromusic.service.djia

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.charset.StandardCharsets

class DjConversationStore(context: Context) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, FILE_NAME))
    private val mutex = Mutex()

    suspend fun history(): List<DjAssistantMessage> = withContext(Dispatchers.IO) {
        mutex.withLock { readMessages() }
    }

    suspend fun add(message: DjAssistantMessage): DjAssistantMessage = withContext(Dispatchers.IO) {
        require(message.text.isNotBlank()) { "Message text must not be blank" }
        require(message.trackId == null || !code.name.monkey.retromusic.service.vault.VaultSong.isVaultId(message.trackId)) {
            "Vault messages are not allowed"
        }
        mutex.withLock {
            val bounded = message.copy(
                text = message.text.take(MAX_TEXT_CHARS),
                trackTitle = message.trackTitle?.take(MAX_METADATA_CHARS),
                trackArtist = message.trackArtist?.take(MAX_METADATA_CHARS)
            )
            writeMessages((listOf(bounded) + readMessages()).take(MAX_MESSAGES))
            bounded
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            writeMessages(readMessages().filterNot { it.id == id })
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock { file.delete() }
    }

    private fun readMessages(): List<DjAssistantMessage> {
        try {
            val json = file.openRead().use { input ->
                JSONArray(String(input.readBytes(), StandardCharsets.UTF_8))
            }
            return (0 until json.length()).mapNotNull { index ->
                val item = json.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                val text = item.optString("text").takeIf(String::isNotBlank) ?: return@mapNotNull null
                val createdAt = item.optLong("created_at", -1L).takeIf { it > 0L } ?: return@mapNotNull null
                val kind = DjAssistantMessageKind.values().firstOrNull { it.name == item.optString("kind") }
                    ?: DjAssistantMessageKind.ASSISTANT
                DjAssistantMessage(
                    id = id,
                    kind = kind,
                    text = text,
                    createdAt = createdAt,
                    trackId = item.optLong("track_id", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE },
                    trackTitle = item.optString("track_title").takeIf(String::isNotBlank),
                    trackArtist = item.optString("track_artist").takeIf(String::isNotBlank)
                )
            }.filterNot { message ->
                message.trackId != null && code.name.monkey.retromusic.service.vault.VaultSong.isVaultId(message.trackId)
            }.sortedByDescending(DjAssistantMessage::createdAt).take(MAX_MESSAGES)
        } catch (_: FileNotFoundException) {
            return emptyList()
        } catch (e: JSONException) {
            throw IOException("The DJ conversation history is invalid.", e)
        }
    }

    private fun writeMessages(messages: List<DjAssistantMessage>) {
        val json = JSONArray()
        messages.forEach { message ->
            json.put(
                JSONObject()
                    .put("id", message.id)
                    .put("kind", message.kind.name)
                    .put("text", message.text)
                    .put("created_at", message.createdAt)
                    .apply {
                        message.trackId?.let { put("track_id", it) }
                        message.trackTitle?.let { put("track_title", it) }
                        message.trackArtist?.let { put("track_artist", it) }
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
        const val FILE_NAME = "dj_assistant_conversation.json"
        const val MAX_MESSAGES = 200
        const val MAX_TEXT_CHARS = 2_000
        const val MAX_METADATA_CHARS = 200
    }
}
