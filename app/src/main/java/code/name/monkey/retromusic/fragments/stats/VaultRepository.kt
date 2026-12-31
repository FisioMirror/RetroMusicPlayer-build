/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.fragments.stats

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import code.name.monkey.retromusic.db.VaultItemDao
import code.name.monkey.retromusic.db.VaultItemEntity
import code.name.monkey.retromusic.service.vault.VaultCipher
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VaultRestoreResult(
    val restored: Boolean,
    val usedFallback: Boolean = false
)

data class VaultImportMetadata(
    val sha256: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val mimeType: String?,
    val displayName: String?
)

/**
 * Repositorio de uso del baúl privado.
 *
 * Responsabilidades:
 * - Copiar/mover audio SAF cifrado a la carpeta privada de la app (`filesDir/vault/`).
 * - Verificar integridad con sha256 antes de borrar el original (si se pide mover).
 * - Persistir cada ítem en `vault_items` (Room).
 * - Nunca borrar originales sin confirmación explícita del llamante (parametro [deleteOriginal]).
 */
class VaultRepository(
    private val context: Context,
    private val vaultItemDao: VaultItemDao,
    private val crypto: VaultCipher = VaultCryptoStore,
    private val documentCreator: (Context, Uri, String, String) -> Uri? = { ctx, treeUri, mimeType, displayName ->
        DocumentsContract.createDocument(ctx.contentResolver, treeUri, mimeType, displayName)
    }
) {

    /** Carpeta privada del baúl (solo accesible por esta app). */
    private val vaultDir: File
        get() = File(context.filesDir, "vault")

    /** Inicializa la carpeta privada si no existe. */
    init {
        VaultStore.ensureDir(context)
    }

    // ── consultas ────────────────────────────────────────────────────────────

    suspend fun listAll(): List<VaultItemEntity> {
        withContext(Dispatchers.IO) { crypto.migrateLegacyFiles(context) }
        return vaultItemDao.listAll()
    }

    suspend fun findBySha256(sha256: String): VaultItemEntity? = vaultItemDao.findBySha256(sha256)

    suspend fun findBySha256In(hashes: List<String>): List<VaultItemEntity> =
        if (hashes.isEmpty()) emptyList() else vaultItemDao.findBySha256In(hashes)

    suspend fun findById(id: Long): VaultItemEntity? = vaultItemDao.findById(id)

    suspend fun listByIds(ids: List<Long>): List<VaultItemEntity> =
        if (ids.isEmpty()) emptyList() else vaultItemDao.listByIds(ids)

    /**
     * F3 — metadatos genéricos del baúl: edita los overrides privados de título, artista y
     * álbum sin tocar el audio cifrado ni los tags internos del archivo. Un campo vacío se
     * guarda como null (vuelve al valor por defecto).
     */
    suspend fun updateMetadata(
        id: Long,
        title: String?,
        artist: String?,
        album: String?
    ): VaultItemEntity? = withContext(Dispatchers.IO) {
        vaultItemDao.updateCustomMetadata(
        id,
        title.cleanMetadata(),
        artist.cleanMetadata(),
        album.cleanMetadata()
        )
        vaultItemDao.findById(id)
    }

    private fun String?.cleanMetadata(): String? {
        val trimmed = this?.trim() ?: return null
        return trimmed.takeIf { it.isNotEmpty() }
    }

    /**
     * Borra un ítem del baúl: fila de `vault_items` + blob privado en `filesDir/vault/`.
     *
     * Devuelve la entidad borrada (o null si no existía) para que el llamante pueda purgar la
     * cola de reproducción vía `MusicPlayerRemote.onVaultItemDeleted(id)`. OJO (Regla 9):
     * el llamante debe pedir confirmación explícita al usuario antes de invocar esto.
     */
    suspend fun deleteItem(id: Long): VaultItemEntity? {
        val item = vaultItemDao.findById(id) ?: return null
        val blob = File(item.blobPath)
        if (blob.exists() && !VaultStore.deleteVaultFile(context, item.blobPath)) {
        throw IOException("Could not securely delete the vault audio file")
        }
        vaultItemDao.deleteById(id)
        return item
    }

    /**
     * F2 — borrado criptográfico del baúl completo: destruye las claves del Keystore,
     * elimina los blobs cifrados, la caché de reproducción y las filas de vault_items.
     * Devuelve cuántos ítems había registrados. El llamante debe confirmar antes (Regla 9).
     */
    suspend fun wipeAll(): Int = withContext(Dispatchers.IO) {
        val count = vaultItemDao.listAll().size
        VaultCryptoStore.cryptoErase(context)
        vaultItemDao.clearAll()
        count
    }

    /** Marca que el original volvió a existir tras [restoreToOriginal]. */
    suspend fun markOriginalRestored(id: Long) = withContext(Dispatchers.IO) {
        vaultItemDao.setOriginalDeleted(id, false)
    }

    // ── copiar/mover al baúl ─────────────────────────────────────────────────

    /**
     * Copia un archivo desde un [Uri] (SAF) al baúl privado.
     *
     * @param uri Uri del archivo obtenido vía SAF (ACTION_OPEN_DOCUMENT / ACTION_OPEN_DOCUMENT_TREE).
     * @param deleteOriginal si es true, borra el original SOLO tras verificar que el sha256
     *                       del destino coincide con el del origen.
     * @return [VaultItemEntity] persistido, o null si no se pudo abrir la fuente o su tamaño no coincide.
     * @throws IOException si falla el cifrado, la verificación o la persistencia del archivo.
     */
    suspend fun addToVault(
        uri: Uri,
        deleteOriginal: Boolean = false,
        metadata: VaultImportMetadata? = null
    ): VaultItemEntity? =
        withContext(Dispatchers.IO) {
            crypto.migrateLegacyFiles(context)
            val sourceStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
            val destFile = File(vaultDir, uniqueFileName())
            var persisted = false
            try {
                val sourceName = metadata?.displayName?.takeIf { it.isNotBlank() } ?: getDisplayName(uri)
                val sourceSize = metadata?.sizeBytes ?: getSize(uri)
                val duration = metadata?.durationMs ?: getDuration(uri)
                val mime = metadata?.mimeType?.takeIf { it.isNotBlank() }
                    ?: context.contentResolver.getType(uri)
                    ?: "audio/*"
                val copied = crypto.encrypt(sourceStream, destFile, context)
                if (metadata?.sha256?.isNotBlank() == true && copied.sha256 != metadata.sha256) {
                    throw IOException("Source content changed during vault import")
                }
                if (copied.bytes != sourceSize && sourceSize >= 0L) {
                    return@withContext null
                }

                val verificationDigest = MessageDigest.getInstance("SHA-256")
                val verified = crypto.copyDecrypted(
                    context,
                    destFile,
                    DISCARD_OUTPUT,
                    verificationDigest
                )
                if (verified.bytes != copied.bytes || verified.sha256 != copied.sha256) {
                    throw IOException("Encrypted vault file failed integrity verification")
                }

                val existing = vaultItemDao.findBySha256(copied.sha256)
                if (existing != null) {
                    discardStagedBlob(destFile)
                    if (deleteOriginal && verifyAndDeleteOriginal(existing, uri, copied.sha256)) {
                        vaultItemDao.setOriginalDeleted(existing.id, true)
                        return@withContext existing.copy(originalDeleted = true)
                    }
                    // originalDeleted reflects whether this call removed the original, not the
                    // historical DB value: a failed delete must be reported as "copied only".
                    return@withContext existing.copy(originalDeleted = false)
                }

                val entity = VaultItemEntity(
                    sha256 = copied.sha256,
                    blobPath = destFile.absolutePath,
                    uri = uri.toString(),
                    sizeBytes = copied.bytes,
                    durationMs = duration,
                    addedAt = System.currentTimeMillis(),
                    originalDeleted = false,
                    customTitle = sourceName.substringAfterLast('/').substringAfterLast('\\')
                        .substringBeforeLast('.', missingDelimiterValue = sourceName)
                        .ifBlank { "Audio" },
                    mimeType = mime
                )
                val id = vaultItemDao.insert(entity)
                if (id < 0L) {
                    discardStagedBlob(destFile)
                    return@withContext vaultItemDao.findBySha256(copied.sha256)
                }
                persisted = true
                val stored = entity.copy(id = id)
                if (deleteOriginal && deleteOriginalUri(uri)) {
                    vaultItemDao.setOriginalDeleted(id, true)
                    stored.copy(originalDeleted = true)
                } else {
                    stored
                }
            } finally {
                try {
                    sourceStream.close()
                } finally {
                    if (!persisted && destFile.exists()) {
                        discardStagedBlob(destFile)
                    }
                }
            }
        }

    /** Restores decrypted audio to the original SAF document without reading from that URI. */
    suspend fun restoreToOriginal(item: VaultItemEntity): Boolean =
        restoreToOriginal(item, null).restored

    suspend fun restoreToOriginal(
        item: VaultItemEntity,
        fallbackTreeUri: Uri?
    ): VaultRestoreResult = withContext(Dispatchers.IO) {
        val originalUri = item.uri?.takeIf { it.isNotBlank() }?.let {
            runCatching { Uri.parse(it) }.getOrNull()
        }
        if (originalUri == null && fallbackTreeUri == null) {
            return@withContext VaultRestoreResult(restored = false)
        }
        val playbackCopy = crypto.createPlaybackCopy(context, File(item.blobPath))
        var fallbackDocumentUri: Uri? = null
        var fallbackCompleted = false
        try {
            val originalOutput = originalUri?.let(::openOriginalOutput)
            if (originalOutput != null) {
                FileInputStream(playbackCopy).use { input ->
                    originalOutput.use { input.copyTo(it) }
                }
                return@withContext VaultRestoreResult(restored = true)
            }
            if (fallbackTreeUri == null) {
                return@withContext VaultRestoreResult(restored = false)
            }
            val fallback = createFallbackDocument(fallbackTreeUri, item, originalUri)
                ?: return@withContext VaultRestoreResult(restored = false)
            fallbackDocumentUri = fallback.uri
            FileInputStream(playbackCopy).use { input ->
                fallback.output.use { input.copyTo(it) }
            }
            fallbackCompleted = true
            VaultRestoreResult(restored = true, usedFallback = true)
        } catch (e: Exception) {
            if (!fallbackCompleted) {
                fallbackDocumentUri?.let(::deleteDocument)
            }
            throw e
        } finally {
            if (playbackCopy.exists() && !playbackCopy.delete()) {
                throw IOException("Could not remove the temporary restored audio copy")
            }
        }
    }

    // ── helpers privados ─────────────────────────────────────────────────────

    private fun openOriginalOutput(uri: Uri): java.io.OutputStream? = try {
        context.contentResolver.openOutputStream(uri, "wt")
    } catch (_: Exception) {
        null
    }

    private fun createFallbackDocument(
        treeUri: Uri,
        item: VaultItemEntity,
        originalUri: Uri?
    ): FallbackDocument? {
        val mimeType = item.mimeType?.trim()?.takeIf { it.isNotEmpty() } ?: "audio/*"
        val documentUri = try {
            documentCreator(
                context,
                treeUri,
                mimeType,
                restoredDisplayName(item, originalUri)
            )
        } catch (_: Exception) {
            null
        } ?: return null
        val output = try {
            context.contentResolver.openOutputStream(documentUri, "wt")
        } catch (_: Exception) {
            null
        }
        if (output == null) {
            deleteDocument(documentUri)
            return null
        }
        return FallbackDocument(documentUri, output)
    }

    private fun restoredDisplayName(item: VaultItemEntity, originalUri: Uri?): String {
        val originalName = originalUri?.let(::queryDisplayName)
        val rawName = originalName
            ?: item.customTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: "restored-audio"
        val safeName = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "restored-audio" }
            .take(180)
        if (originalName != null) return safeName
        val extension = extensionForMime(item.mimeType)
        return if (extension.isNotEmpty() && !safeName.endsWith(extension, ignoreCase = true)) {
            safeName + extension
        } else {
            safeName
        }
    }

    private fun extensionForMime(mimeType: String?): String = when (
        mimeType?.substringBefore(';')?.trim()?.lowercase()
    ) {
        "audio/mpeg", "audio/mp3" -> ".mp3"
        "audio/mp4", "audio/m4a", "audio/x-m4a" -> ".m4a"
        "audio/ogg", "audio/vorbis" -> ".ogg"
        "audio/flac", "audio/x-flac" -> ".flac"
        "audio/wav", "audio/x-wav" -> ".wav"
        "audio/webm" -> ".webm"
        "audio/aac" -> ".aac"
        else -> ""
    }

    private fun deleteDocument(uri: Uri?) {
        if (uri == null) return
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (_: Exception) {
        }
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
            } else {
                null
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun getDisplayName(uri: Uri): String = queryDisplayName(uri) ?: "audio"

    private data class FallbackDocument(
        val uri: Uri,
        val output: java.io.OutputStream
    )

    private fun getSize(uri: Uri): Long {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0) cursor.getLong(idx) else -1L
                } else -1L
            } ?: -1L
        } catch (e: Exception) {
            -1L
        }
    }

    private fun getDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: -1L
        } catch (_: Exception) {
            -1L
        } finally {
            retriever.release()
        }
    }

    private fun uniqueFileName(): String {
        return UUID.randomUUID().toString() + ".vault"
    }

    private fun verifyAndDeleteOriginal(
        item: VaultItemEntity,
        uri: Uri,
        sourceSha256: String
    ): Boolean = sourceSha256 == item.sha256 && deleteOriginalUri(uri)

    private fun discardStagedBlob(file: File) {
        if (file.exists() && !VaultStore.deleteVaultFile(context, file.absolutePath)) {
            throw IOException("Could not remove a staged encrypted vault file")
        }
    }

    private fun deleteOriginalUri(uri: Uri): Boolean {
        return try {
            context.contentResolver.delete(uri, null, null) > 0
        } catch (e: SecurityException) {
            // Android 11+ needs the user's consent via MediaStore.createDeleteRequest before the
            // app can delete a MediaStore item it does not own. The vault copy is already
            // persisted and verified, so the caller reports "copied only" instead of failing.
            false
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        private val DISCARD_OUTPUT = object : java.io.OutputStream() {
            override fun write(value: Int) = Unit
            override fun write(buffer: ByteArray, offset: Int, length: Int) = Unit
        }

        @Volatile
        private var instance: VaultRepository? = null

        fun getInstance(context: Context, vaultItemDao: VaultItemDao): VaultRepository {
            return instance ?: synchronized(this) {
                instance ?: VaultRepository(context, vaultItemDao).also { instance = it }
            }
        }
    }
}
