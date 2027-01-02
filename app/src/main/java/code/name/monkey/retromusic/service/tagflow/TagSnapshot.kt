package code.name.monkey.retromusic.service.tagflow

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.util.logE
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import java.io.File
import java.io.FileOutputStream

data class TagFieldSnapshot(
    val key: String,
    val value: String = "",
    val present: Boolean = false
)

data class TagArtworkSnapshot(
    val mimeType: String = "",
    val data: String = ""
)

data class TagSnapshot(
    val path: String,
    val fields: List<TagFieldSnapshot>,
    val replayGainFields: List<TagFieldSnapshot> = emptyList(),
    val extraFields: List<TagFieldSnapshot> = emptyList(),
    val artworkCaptured: Boolean = false,
    val artwork: List<TagArtworkSnapshot> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
) {
    fun standardValues(): Map<FieldKey, String> = fields.mapNotNull { field ->
        val key = runCatching { FieldKey.valueOf(field.key) }.getOrNull() ?: return@mapNotNull null
        key to field.value
    }.toMap()

    fun replayGainValues(): Map<String, String> =
        replayGainFields.associate { it.key to it.value }

    fun extraValues(): Map<String, String> =
        extraFields.associate { it.key to it.value }

    fun artworkBytes(): List<ByteArray>? {
        if (!artworkCaptured) return null
        return try {
            artwork.map { Base64.decode(it.data, Base64.DEFAULT) }
        } catch (e: Exception) {
            null
        }
    }

    fun artworkMimeTypes(): List<String> = artwork.map { it.mimeType }
}

private const val TAG_SNAPSHOT_SCHEMA = 1

private data class TagSnapshotFile(
    val schema: Int = TAG_SNAPSHOT_SCHEMA,
    val snapshots: List<TagSnapshot> = emptyList()
)

object TagSnapshotCapture {
    val standardFields: List<FieldKey> = listOf(
        FieldKey.TITLE,
        FieldKey.ARTIST,
        FieldKey.ALBUM,
        FieldKey.ALBUM_ARTIST,
        FieldKey.COMPOSER,
        FieldKey.YEAR,
        FieldKey.GENRE,
        FieldKey.TRACK,
        FieldKey.DISC_NO,
        FieldKey.TRACK_TOTAL,
        FieldKey.DISC_TOTAL,
        FieldKey.RECORD_LABEL,
        FieldKey.LYRICIST,
        FieldKey.LYRICS,
        FieldKey.BPM,
        FieldKey.KEY,
        FieldKey.COMMENT,
        FieldKey.CUSTOM1,
        FieldKey.CUSTOM2,
        FieldKey.CUSTOM3,
        FieldKey.CUSTOM4,
        FieldKey.CUSTOM5
    )

    val replayGainFields: List<String> = listOf(
        "REPLAYGAIN_TRACK_GAIN",
        "REPLAYGAIN_TRACK_PEAK",
        "REPLAYGAIN_ALBUM_GAIN",
        "REPLAYGAIN_ALBUM_PEAK",
        "R128_TRACK_GAIN",
        "R128_ALBUM_GAIN"
    )

    fun capture(file: File): TagSnapshot? {
        if (!file.isFile || !file.canRead()) return null
        return try {
            val tag = AudioFileIO.read(file).tagOrCreateAndSetDefault
            val artworkData = captureArtwork(tag) ?: return null
            val (artworkCaptured, artwork) = artworkData
            TagSnapshot(
                path = file.absolutePath,
                fields = standardFields.map { field -> readStandardField(tag, field) },
                replayGainFields = replayGainFields.map { key -> readExtraField(tag, key) },
                extraFields = listOf("COPYRIGHT").map { key -> readExtraField(tag, key) },
                artworkCaptured = artworkCaptured,
                artwork = artwork
            )
        } catch (e: Exception) {
            logE("No se pudo crear snapshot de tags (${e.javaClass.simpleName})")
            null
        }
    }

    private fun captureArtwork(tag: Tag): Pair<Boolean, List<TagArtworkSnapshot>>? {
        val artworks = try {
            tag.artworkList
        } catch (e: Exception) {
            return null
        }
        return try {
            true to artworks.map { artwork ->
                val bytes = artwork.binaryData
                TagArtworkSnapshot(
                    mimeType = runCatching { artwork.mimeType }.getOrNull().orEmpty(),
                    data = Base64.encodeToString(bytes, Base64.NO_WRAP)
                )
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun readStandardField(tag: Tag, field: FieldKey): TagFieldSnapshot {
        val value = runCatching { tag.getFirst(field) }.getOrNull()
        return TagFieldSnapshot(field.name, value.orEmpty(), value != null)
    }

    private fun readExtraField(tag: Tag, key: String): TagFieldSnapshot {
        val candidates = if (key == "COPYRIGHT") {
            listOf(key, "TCOP", key.lowercase(), "tcop", "----:com.apple.iTunes:${key.lowercase()}")
        } else {
            listOf(key, key.lowercase(), "----:com.apple.iTunes:${key.lowercase()}")
        }
        for (candidate in candidates) {
            val value = runCatching { tag.getFirst(candidate) }.getOrNull()
            if (value != null) return TagFieldSnapshot(key, value, true)
        }
        val fields = runCatching { tag.getFields("TXXX") }.getOrNull().orEmpty()
        val descriptions = if (key == "COPYRIGHT") listOf(key, "TCOP") else listOf(key)
        for (field in fields) {
            val body = (field as? AbstractID3v2Frame)?.body as? FrameBodyTXXX ?: continue
            if (descriptions.any { body.description.equals(it, ignoreCase = true) }) {
                val value = body.text
                if (value != null) return TagFieldSnapshot(key, value, true)
            }
        }
        return TagFieldSnapshot(key)
    }
}

class TagSnapshotStore(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)
    private val mutex = Mutex()
    private val gson = Gson()

    suspend fun save(snapshots: List<TagSnapshot>): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val safeSnapshots = snapshots.filter {
                isValidSnapshotPath(it.path) && !isVault(it.path)
            }
            if (safeSnapshots.size > MAX_SNAPSHOTS) return@withLock false
            val encoded = gson.toJson(TagSnapshotFile(snapshots = safeSnapshots))
            if (encoded.toByteArray(Charsets.UTF_8).size > MAX_JSON_BYTES) return@withLock false
            val atomic = AtomicFile(file)
            var output: FileOutputStream? = null
            try {
                val stream = atomic.startWrite()
                output = stream
                stream.bufferedWriter().use { writer ->
                    writer.write(encoded)
                }
                atomic.finishWrite(stream)
                output = null
                true
            } catch (e: Exception) {
                output?.let { runCatching { atomic.failWrite(it) } }
                logE("No se pudo persistir el undo de tags (${e.javaClass.simpleName})")
                false
            }
        }
    }

    suspend fun latest(): List<TagSnapshot> = withContext(Dispatchers.IO) {
        mutex.withLock { readLocked() }
    }

    suspend fun count(): Int = withContext(Dispatchers.IO) {
        mutex.withLock { readLocked().size }
    }

    suspend fun clear(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val deleted = !file.exists() || file.delete()
                File(file.absolutePath + ".bak").delete()
                deleted
            } catch (e: Exception) {
                logE("No se pudo limpiar el undo de tags (${e.javaClass.simpleName})")
                false
            }
        }
    }

    private fun readLocked(): List<TagSnapshot> {
        if (!file.isFile || file.length() > MAX_JSON_BYTES) return emptyList()
        return try {
            val decoded = gson.fromJson(file.readText(), TagSnapshotFile::class.java)
            if (decoded?.schema != TAG_SNAPSHOT_SCHEMA) return emptyList()
            decoded.snapshots.orEmpty().mapNotNull { snapshot ->
                val path = snapshot.path.orEmpty()
                if (!isValidSnapshotPath(path) || isVault(path)) return@mapNotNull null
                val fields = snapshot.fields.orEmpty().filter { it.key.isNotBlank() }
                val replayGain = snapshot.replayGainFields.orEmpty().filter { it.key.isNotBlank() }
                val extra = snapshot.extraFields.orEmpty().filter { it.key.isNotBlank() }
                val artwork = snapshot.artwork.orEmpty()
                snapshot.copy(
                    path = path,
                    fields = fields,
                    replayGainFields = replayGain,
                    extraFields = extra,
                    artwork = artwork
                )
            }
        } catch (e: Exception) {
            logE("Snapshot de tags ilegible (${e.javaClass.simpleName})")
            emptyList()
        }
    }

    private fun isVault(path: String): Boolean {
        if (suspiciousVaultPath(path)) return true
        return runCatching { VaultCryptoStore.isVaultFile(appContext, File(path)) }.getOrDefault(true)
    }

    private fun isValidSnapshotPath(path: String): Boolean =
        path.isNotBlank() && path.startsWith(File.separator) &&
            path.split('/').none { it == ".." } &&
            path.none { it <= '\u001F' || it == '\u007F' }

    private companion object {
        const val FILE_NAME = "tag_undo.json"
        const val MAX_SNAPSHOTS = TAG_BACKUP_MAX_SONGS
        const val MAX_JSON_BYTES = 50 * 1024 * 1024
    }
}
