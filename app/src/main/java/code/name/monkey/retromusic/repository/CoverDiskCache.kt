package code.name.monkey.retromusic.repository

import android.content.Context
import code.name.monkey.retromusic.network.DownloadedImage
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * I5 — Caché binaria dedicada de portadas remotas, con TTL (30 días por defecto).
 *
 * - Cada entrada guarda los bytes de la imagen (`<sha256>.bin`) y un sidecar JSON
 *   (`<sha256>.meta`) con `expiresAt` y `mimeType`. La clave es la URL de la portada.
 * - Al leer, si el sidecar expiró o falta el `.bin`, se borran ambos y se devuelve `null`.
 * - La purga de expiradas está acotada por tiempo ([PURGE_INTERVAL_MS]) y se ejecuta
 *   perezosamente en lecturas/escrituras; además se corre un barrido al arrancar la app
 *   ([purgeExpired]) y desde la acción manual «Limpiar caché» de Ajustes.
 * - Topes: [MAX_ENTRIES] entradas y [MAX_BYTES] en disco. Al exceder el tope de entradas
 *   se reutiliza [selectEvictions] (primero expiradas, luego las más antiguas).
 * - Vive en `filesDir/cover-cache` (almacenamiento privado, fuera de MediaStore y del baúl).
 */
class CoverDiskCache(
    private val root: File,
    private val ttlMillis: Long = DEFAULT_TTL_MS,
    private val maxEntries: Int = MAX_ENTRIES,
    private val maxBytes: Long = MAX_BYTES,
    private val now: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "cover-cache"))

    private val lock = Any()
    private var lastPurgeAt = 0L

    fun get(url: String): DownloadedImage? = synchronized(lock) {
        purgeExpiredIfDueLocked()
        val key = hashKey(url)
        val metaFile = File(root, "$key.meta")
        val binFile = File(root, "$key.bin")
        if (!metaFile.exists() || !binFile.exists()) {
            deleteEntryFiles(key)
            return@synchronized null
        }
        val meta = runCatching { JSONObject(metaFile.readText()) }.getOrNull()
        val expiresAt = meta?.optLong("expiresAt", 0L) ?: 0L
        if (expiresAt < now() || binFile.length() <= 0L) {
            deleteEntryFiles(key)
            return@synchronized null
        }
        val mime = meta?.optString("mimeType").orEmpty()
        val bytes = runCatching { binFile.readBytes() }.getOrNull() ?: return@synchronized null
        if (bytes.isEmpty()) {
            deleteEntryFiles(key)
            return@synchronized null
        }
        DownloadedImage(bytes, mime)
    }

    fun put(url: String, image: DownloadedImage) {
        if (image.bytes.isEmpty()) return
        synchronized(lock) {
            runCatching {
                root.mkdirs()
                purgeExpiredIfDueLocked()
                val key = hashKey(url)
                val binFile = File(root, "$key.bin")
                val metaFile = File(root, "$key.meta")
                writeAtomically(binFile, image.bytes)
                val meta = JSONObject().apply {
                    put("expiresAt", now() + ttlMillis)
                    put("mimeType", image.mimeType)
                    put("size", image.bytes.size)
                }
                writeAtomically(metaFile, meta.toString().toByteArray(Charsets.UTF_8))
                trimLocked()
            }
        }
    }

    fun clear() = synchronized(lock) {
        root.listFiles()?.forEach { it.deleteRecursively() }
        root.mkdirs()
        lastPurgeAt = now()
    }

    fun purgeExpired() = synchronized(lock) {
        purgeExpiredLocked()
    }

    private fun purgeExpiredIfDueLocked() {
        val current = now()
        if (current - lastPurgeAt < PURGE_INTERVAL_MS) return
        lastPurgeAt = current
        purgeExpiredLocked()
    }

    private fun purgeExpiredLocked() {
        val current = now()
        root.listFiles()?.filter { it.isFile && it.name.endsWith(".meta") }?.forEach { metaFile ->
            val key = metaFile.name.removeSuffix(".meta")
            val expiresAt = runCatching {
                JSONObject(metaFile.readText()).optLong("expiresAt", 0L)
            }.getOrDefault(0L)
            if (expiresAt < current || !File(root, "$key.bin").exists()) {
                deleteEntryFiles(key)
            }
        }
        // Limpia temporales huérfanos de escrituras interrumpidas.
        root.listFiles()?.filter { it.isFile && it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    private fun trimLocked() {
        // 1) tope de entradas, con evicción determinista (expiradas primero, luego más viejas).
        val entries = root.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".meta") }
            ?.mapNotNull { metaFile ->
                val key = metaFile.name.removeSuffix(".meta")
                val expiresAt = runCatching {
                    JSONObject(metaFile.readText()).optLong("expiresAt", 0L)
                }.getOrDefault(0L)
                val binFile = File(root, "$key.bin")
                if (!binFile.exists()) {
                    deleteEntryFiles(key)
                    null
                } else {
                    CachedEntry(key, binFile.lastModified(), expiresAt)
                }
            }.orEmpty()
        if (entries.size > maxEntries) {
            selectEvictions(entries, maxEntries, now()).forEach { deleteEntryFiles(it) }
        }
        // 2) tope de bytes global: evicta los .bin más viejos.
        val bins = root.listFiles()?.filter { it.isFile && it.name.endsWith(".bin") }.orEmpty()
        var total = bins.sumOf { it.length() }
        if (total > maxBytes) {
            for (bin in bins.sortedBy { it.lastModified() }) {
                if (total <= maxBytes) break
                val size = bin.length()
                deleteEntryFiles(bin.name.removeSuffix(".bin"))
                total -= size
            }
        }
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(root, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw java.io.IOException("No se pudo publicar ${target.name}")
        }
    }

    private fun deleteEntryFiles(key: String) {
        File(root, "$key.bin").delete()
        File(root, "$key.meta").delete()
    }

    private fun hashKey(url: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val PURGE_INTERVAL_MS = 5L * 60L * 1000L
        const val DEFAULT_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        const val MAX_ENTRIES = 1000
        const val MAX_BYTES = 128L * 1024L * 1024L
    }
}
