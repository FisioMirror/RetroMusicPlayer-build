package code.name.monkey.retromusic.repository

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * I5 — Caché privada y con TTL para metadatos y letras.
 * No guarda llaves API ni contenido del baúl. Los archivos se guardan dentro de
 * filesDir y nunca se exponen como MediaStore.
 */
class MetadataDiskCache(context: Context, private val ttlMillis: Long = 30L * 24L * 60L * 60L * 1000L) {
    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "metadata-cache").apply { mkdirs() }

    /** Serializa acceso a disco: la caché se usa desde varias corrutinas y el tmp/rename no es atómico. */
    private val lock = Any()

    fun getMetadata(key: String): TrackMetadata? = synchronized(lock) {
        readJson("metadata", key)?.let(::metadataFromJson)
    }

    fun putMetadata(key: String, value: TrackMetadata) = synchronized(lock) {
        val json = JSONObject().apply {
            put("title", value.title)
            put("artist", value.artist)
            put("album", value.album)
            put("year", value.year ?: JSONObject.NULL)
            put("genre", value.genre)
            put("mbid", value.mbid)
            put("coverUrl", value.coverUrl)
            put("lyrics", value.lyrics)
            put("syncedLyrics", value.syncedLyrics)
            put("wordSynced", value.wordSynced)
            put("source", value.source)
        }
        writeJson("metadata", key, json)
    }

    fun getLyrics(key: String): Pair<String, Boolean>? = synchronized(lock) {
        readJson("lyrics", key)?.let { json ->
            val text = json.optString("text")
            if (text.isBlank()) null else text to json.optBoolean("wordSynced", false)
        }
    }

    fun putLyrics(key: String, text: String, wordSynced: Boolean) = synchronized(lock) {
        writeJson(
            "lyrics",
            key,
            JSONObject().apply {
                put("text", text)
                put("wordSynced", wordSynced)
            }
        )
    }

    fun clear() = synchronized(lock) {
        root.listFiles()?.forEach { it.deleteRecursively() }
        root.mkdirs()
    }

    fun purgeExpired() = synchronized(lock) {
        purgeExpiredLocked()
    }

    private fun purgeExpiredLocked() {
        val now = System.currentTimeMillis()
        root.listFiles()?.forEach { typeDir ->
            if (!typeDir.isDirectory) return@forEach
            typeDir.listFiles()?.forEach { file ->
                val json = runCatching { JSONObject(file.readText()) }.getOrNull()
                if (json == null || json.optLong("expiresAt", 0L) < now) file.delete()
            }
        }
    }

    private fun readJson(type: String, key: String): JSONObject? {
        purgeExpiredLocked()
        val file = cacheFile(type, key)
        if (!file.exists()) return null
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return null
        if (json.optLong("expiresAt", 0L) < System.currentTimeMillis()) {
            file.delete()
            return null
        }
        return json.optJSONObject("payload")
    }

    private fun writeJson(type: String, key: String, payload: JSONObject) {
        val file = cacheFile(type, key)
        val envelope = JSONObject().apply {
            put("expiresAt", System.currentTimeMillis() + ttlMillis)
            put("payload", payload)
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(envelope.toString())
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.delete()
        }
        trimToSizeLocked()
    }

    /** Tope de disco: si la caché supera [MAX_BYTES], borra primero los archivos más viejos. */
    private fun trimToSizeLocked() {
        val files = root.listFiles()?.flatMap { dir ->
            if (dir.isDirectory) dir.listFiles()?.toList() ?: emptyList() else emptyList()
        } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= MAX_BYTES) break
            total -= file.length()
            file.delete()
        }
    }

    private fun cacheFile(type: String, key: String): File {
        val typeDir = File(root, type).apply { mkdirs() }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(typeDir, "$digest.json")
    }

    private fun metadataFromJson(json: JSONObject): TrackMetadata =
        TrackMetadata(
            title = json.optNullable("title"),
            artist = json.optNullable("artist"),
            album = json.optNullable("album"),
            year = json.optNullable("year")?.toIntOrNull(),
            genre = json.optNullable("genre"),
            mbid = json.optNullable("mbid"),
            coverUrl = json.optNullable("coverUrl"),
            lyrics = json.optNullable("lyrics"),
            syncedLyrics = json.optNullable("syncedLyrics"),
            wordSynced = json.optBoolean("wordSynced", false),
            source = json.optString("source", "Cache")
        )

    private fun JSONObject.optNullable(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }

    companion object {
        /** Tope de la caché en disco: 50 MB. Al superarlo se evictan primero los más viejos. */
        private const val MAX_BYTES = 50L * 1024L * 1024L
    }
}
