/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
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
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.repository

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import code.name.monkey.retromusic.service.staging.StagingAssetDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

enum class LibraryImportStatus {
    IMPORTED,
    DUPLICATE,
    FAILED
}

data class LibraryImportResult(
    val status: LibraryImportStatus,
    val id: Long? = null
)

/**
 * Copia audio seleccionado por el usuario a la biblioteca general sin borrar el original.
 * En Android Q+ usa MediaStore con IS_PENDING; en versiones anteriores copia a Music/RetroMusic
 * y solicita un escaneo. La detección de duplicados compara SHA-256 con entradas de MediaStore
 * que tengan el mismo tamaño, por lo que también funciona si el nombre de archivo cambió.
 */
class LibraryImportRepository(
    private val context: Context
) {

    private val resolver get() = context.contentResolver

    suspend fun findDuplicate(draft: StagingAssetDraft): Long? = withContext(Dispatchers.IO) {
        if (draft.validationFailed || draft.sha256.isBlank() || draft.sizeBytes <= 0L) {
            return@withContext null
        }
        val candidateIds = mutableListOf<Long>()
        try {
            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID),
                "${MediaStore.Audio.Media.SIZE} = ?",
                arrayOf(draft.sizeBytes.toString()),
                null
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                if (idColumn >= 0) {
                    while (cursor.moveToNext()) candidateIds.add(cursor.getLong(idColumn))
                }
            }
        } catch (e: Exception) {
            return@withContext null
        }

        for (id in candidateIds) {
            val candidateUri = ContentUris.withAppendedId(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                id
            )
            val candidateSha = try {
                resolver.openInputStream(candidateUri)?.use { input -> sha256(input) }
            } catch (e: Exception) {
                null
            }
            if (candidateSha == draft.sha256) return@withContext id
        }
        null
    }

    suspend fun importToLibrary(draft: StagingAssetDraft): LibraryImportResult {
        if (draft.validationFailed || draft.sha256.isBlank()) {
            return LibraryImportResult(LibraryImportStatus.FAILED)
        }
        findDuplicate(draft)?.let { duplicateId ->
            return LibraryImportResult(LibraryImportStatus.DUPLICATE, duplicateId)
        }
        return try {
            withContext(Dispatchers.IO) {
                val source = Uri.parse(draft.sourceUri)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    importWithMediaStore(source, draft)
                } else {
                    importWithFile(source, draft)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LibraryImportResult(LibraryImportStatus.FAILED)
        }
    }

    private fun importWithMediaStore(source: Uri, draft: StagingAssetDraft): LibraryImportResult {
        val mimeType = draft.mimeType?.takeIf { it.startsWith("audio/") }
            ?: resolver.getType(source)
            ?: "audio/mpeg"
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName(draft))
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(
                MediaStore.Audio.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_MUSIC}/RetroMusic/"
            )
            put(MediaStore.Audio.Media.IS_PENDING, 1)
            if (draft.durationMs > 0L) {
                put(MediaStore.Audio.Media.DURATION, draft.durationMs)
            }
        }
        val target = resolver.insert(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
            values
        ) ?: return LibraryImportResult(LibraryImportStatus.FAILED)

        return try {
            resolver.openInputStream(source)?.use { input ->
                resolver.openOutputStream(target, "w")?.use { output ->
                    input.copyTo(output)
                } ?: throw IOException("Could not open MediaStore output")
            } ?: throw IOException("Could not open audio source")
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            if (resolver.update(target, values, null, null) <= 0) {
                throw IOException("Could not publish MediaStore audio")
            }
            LibraryImportResult(
                LibraryImportStatus.IMPORTED,
                ContentUris.parseId(target)
            )
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            LibraryImportResult(LibraryImportStatus.FAILED)
        }
    }

    private suspend fun importWithFile(source: Uri, draft: StagingAssetDraft): LibraryImportResult {
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "RetroMusic"
        )
        if (!directory.exists() && !directory.mkdirs()) {
            return LibraryImportResult(LibraryImportStatus.FAILED)
        }
        val target = uniqueFile(directory, displayName(draft))
        return try {
            resolver.openInputStream(source)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("Could not open audio source")
            val mimeType = draft.mimeType?.takeIf { it.startsWith("audio/") }
                ?: resolver.getType(source)
            val scanned = withTimeoutOrNull(SCAN_TIMEOUT_MS) {
                suspendCancellableCoroutine { continuation ->
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(target.absolutePath),
                        if (mimeType == null) null else arrayOf(mimeType),
                        MediaScannerConnection.OnScanCompletedListener { _, scanUri ->
                            if (continuation.isActive) {
                                continuation.resumeWith(Result.success(scanUri != null))
                            }
                        }
                    )
                }
            }
            if (scanned != true) throw IOException("MediaStore scan failed")
            LibraryImportResult(LibraryImportStatus.IMPORTED)
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (e: Exception) {
            target.delete()
            LibraryImportResult(LibraryImportStatus.FAILED)
        }
    }

    private fun displayName(draft: StagingAssetDraft): String {
        val name = draft.rawTitle
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        return name.ifBlank { "audio-${System.currentTimeMillis()}.mp3" }
    }

    private fun uniqueFile(directory: File, displayName: String): File {
        val safeName = displayName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .ifBlank { "audio" }
        val dot = safeName.lastIndexOf('.')
        val base = if (dot > 0) safeName.substring(0, dot) else safeName
        val extension = if (dot > 0) safeName.substring(dot) else ""
        var candidate = File(directory, safeName)
        var index = 1
        while (candidate.exists()) {
            candidate = File(directory, "$base ($index)$extension")
            index++
        }
        return candidate
    }

    private fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val SCAN_TIMEOUT_MS = 10_000L
    }
}
