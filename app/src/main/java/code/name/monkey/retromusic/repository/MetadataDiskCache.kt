package code.name.monkey.retromusic.repository

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * I5 — Caché privada y con TTL para metadatos y letras.
 *
 * - Cada entrada se escribe con `expiresAt` (ahora + `ttlMillis`, default 30 días) y se valida
 *   al leer: si expiró, se borra y se devuelve `null`.
 * - **Purga automática acotada**: [purgeExpired] corre de forma lazy y limitada por tiempo
 *   [lastPurgeAt] (no más de una vez cada [PURGE_INTERVAL_MS]) al leer y al escribir, así no
 *   se escanea todo el directorio en cada operación. Las entradas expiradas también se borran
 *   individualmente al leer.
 * - **Tope de entradas**: [MAX_ENTRIES] por tipo (metadata / lyrics). Al escribir y exceder el
 *   tope se evictan determinísticamente: primero las expiradas, luego las más viejas por
 *   `expiresAt`/momento de escritura. La decisión está en [selectEvictions], 100 % pura.
 * - [MAX_BYTES] sigue como tope global de disco (50 MB) por si acaso.
 * - `clear()` y `purgeExpired()` se mantienen públicos para la acción manual «Limpiar caché».
 * - No guarda llaves API ni contenido del baúl. Los archivos están en filesDir y nunca se
 *   exponen como MediaStore. Las portadas de álbum las gestiona Glide con su propio caché de
 *   disco automático; este caché cubre metadatos y letras.
 */
class MetadataDiskCache(context: Context, private val ttlMillis: Long = 30L * 24L * 60L * 60L * 1000L) {
    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "metadata-cache").apply { mkdirs() }

    /** Serializa acceso a disco: la caché se usa desde varias corrutinas y el tmp/rename no es atómico. */
    private val lock = Any()

    /** Última vez que se corrió la purga de expiradas (en memoria, por instancia). */
    private var lastPurgeAt = 0L

    fun getMetadata(key: String): TrackMetadata? = synchronized(lock) {
        readJson("metadata", key)?.let(::metadataFromJson)
    }

    fun putMetadata(key: String, value: TrackMetadata) = synchronized(lock) {
        purgeExpiredIfDueLocked()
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
        purgeExpiredIfDueLocked()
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

    /** Purga de expiradas limitada por tiempo: no corre más de una vez cada [PURGE_INTERVAL_MS]. */
    private fun purgeExpiredIfDueLocked() {
        val now = System.currentTimeMillis()
        if (now - lastPurgeAt < PURGE_INTERVAL_MS) return
        lastPurgeAt = now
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
        purgeExpiredIfDueLocked()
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

    /**
     * Tope de tamaño: [MAX_BYTES] de disco global y [MAX_ENTRIES] por tipo.
     * Se corre tras cada escritura. La evicción por entradas es determinista y barata: solo lee
     * JSON cuando el tipo ya supera el tope de entradas.
     */
    private fun trimToSizeLocked() {
        val now = System.currentTimeMillis()
        // 1) tope de bytes global (disco): evita que crezca sin límite, sin leer JSON.
        val allFiles = root.listFiles()?.flatMap { dir ->
            if (dir.isDirectory) dir.listFiles()?.filter { it.isFile } ?: emptyList() else emptyList()
        } ?: return
        var total = allFiles.sumOf { it.length() }
        if (total > MAX_BYTES) {
            for (file in allFiles.sortedBy { it.lastModified() }) {
                if (total <= MAX_BYTES) break
                total -= file.length()
                file.delete()
            }
        }
        // 2) tope de entradas por tipo (metadata / lyrics): evict las más viejas primero.
        root.listFiles()?.forEach { typeDir ->
            if (!typeDir.isDirectory) return@forEach
            val files = typeDir.listFiles()?.filter { it.isFile } ?: emptyList()
            if (files.size <= MAX_ENTRIES) return@forEach
            selectEvictions(entriesOf(typeDir), MAX_ENTRIES, now).forEach { key ->
                File(typeDir, key).delete()
            }
        }
    }

    /** Lee (key, writtenAt, expiresAt) de los archivos de un tipo. writtenAt = mtime del archivo. */
    private fun entriesOf(typeDir: File): List<CachedEntry> {
        return typeDir.listFiles()?.filter { it.isFile }?.mapNotNull { file ->
            val json = runCatching { JSONObject(file.readText()) }.getOrNull()
            val expiresAt = json?.optLong("expiresAt", 0L) ?: 0L
            val writtenAt = file.lastModified()
            CachedEntry(file.name, writtenAt, expiresAt)
        } ?: emptyList()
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
        /** No purgar más de una vez cada este intervalo en lecturas/escrituras (la purga lee todo el directorio). */
        private const val PURGE_INTERVAL_MS = 5L * 60L * 1000L
        /** Máximo de entradas por tipo (metadata / lyrics). Al exceder, se evictan las más viejas. */
        private const val MAX_ENTRIES = 2000
        /** Tope de la caché en disco: 50 MB. Al superarlo se evictan primero los más viejos. */
        private const val MAX_BYTES = 50L * 1024L * 1024L
    }
}

/** Entrada de caché para decidir evicción. `writtenAt` y `expiresAt` en millis (epoch). */
data class CachedEntry(val key: String, val writtenAt: Long, val expiresAt: Long)

/**
 * Decide qué claves evictar dado un tope de entradas.
 *
 * Estrategia determinista y barata (sin disco, sin corrutinas, 100 % pura):
 * 1. Se evictan primero todas las expiradas (`expiresAt < now`), ordenadas por `expiresAt`
 *    ascendente y desempate por `key` (orden natural de String).
 * 2. Si tras eso aún superan [maxEntries], se evictan las válidas más viejas
 *    (`writtenAt` ascendente, desempate por `key`).
 *
 * Devuelve las claves a evictar. No modifica estado ni toca disco: fácil de testear unitario.
 * - `maxEntries <= 0` → evictar todo.
 * - `expiresAt == now` se considera válida (no expirada aún).
 * - Entradas con mismo timestamp → orden estable por `key`.
 */
fun selectEvictions(
    entries: List<CachedEntry>,
    maxEntries: Int,
    now: Long = System.currentTimeMillis()
): List<String> {
    val cap = maxEntries.coerceAtLeast(0)
    val expired = entries.filter { it.expiresAt < now }
        .sortedWith(compareBy<CachedEntry>({ it.expiresAt }, { it.key }))
    val valid = entries.filter { it.expiresAt >= now }
        .sortedWith(compareBy<CachedEntry>({ it.writtenAt }, { it.key }))
    val evict = mutableListOf<String>()
    evict += expired.map { it.key }
    val validToEvict = (valid.size - cap).coerceAtLeast(0)
    if (validToEvict > 0) {
        evict += valid.take(validToEvict).map { it.key }
    }
    return evict
}
