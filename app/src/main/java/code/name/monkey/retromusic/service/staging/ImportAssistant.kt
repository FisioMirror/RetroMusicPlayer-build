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
package code.name.monkey.retromusic.service.staging

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import code.name.monkey.retromusic.db.VaultItemDao
import code.name.monkey.retromusic.util.TitleCleaner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest

/**
 * Prepara borradores de importación sin modificar archivos ni bases de datos.
 * Calcula SHA-256 por streaming, lee metadatos básicos y marca duplicados del baúl y del propio lote.
 */
class ImportAssistant(
    private val context: Context,
    private val vaultItemDao: VaultItemDao,
    private val headerValidator: (Context, Uri) -> Boolean = { ctx, uri ->
        AudioHeaderValidator.validate(ctx, uri)
    },
    private val metadataReader: (Context, Uri) -> AudioMetadata = { ctx, uri ->
        AudioMetadataReader.read(ctx, uri)
    }
) {

    private val cleaner = TitleCleaner

    suspend fun prepareUris(uris: List<Uri>): List<StagingAssetDraft> =
        withContext(Dispatchers.IO) {
            val drafts = uris.map { uri ->
                try {
                    prepareUri(uri)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    StagingAssetDraft.fromUri(
                        uri = uri.toString(),
                        sha256 = "",
                        sizeBytes = 0L,
                        rawTitle = uri.lastPathSegment ?: "Audio",
                        mimeType = getMimeType(uri)
                    ).copy(validationFailed = true)
                }
            }
            val seen = mutableMapOf<String, Long>()
            drafts.map { draft ->
                if (draft.validationFailed || draft.sha256.isBlank()) {
                    draft
                } else {
                    val previous = seen[draft.sha256]
                    if (previous != null) {
                        draft.asDuplicateOf(previous)
                    } else {
                        seen[draft.sha256] = draft.duplicateOf ?: -1L
                        draft
                    }
                }
            }
        }

    private suspend fun prepareUri(uri: Uri): StagingAssetDraft {
        val snapshot = hashSource(uri) ?: throw IOException("Could not open audio source")
        val rawTitle = queryDisplayName(uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Audio"
        val fileName = rawTitle
            .substringAfterLast('/')
            .substringAfterLast('\\')
        val titleBase = fileName.substringBeforeLast('.', fileName)
        val existing = vaultItemDao.findBySha256(snapshot.sha256)
        val headerValid = runCatching { headerValidator(context, uri) }.getOrDefault(false)
        val embedded = runCatching { metadataReader(context, uri) }.getOrNull()
            ?: AudioMetadata()
        val embeddedTitle = embedded.title?.trim()?.takeIf { it.isNotBlank() }
        val extractedTitle = embeddedTitle ?: titleBase
        val extractedArtist = embedded.artist?.trim()?.takeIf { it.isNotBlank() }
        val extractedAlbum = embedded.album?.trim()?.takeIf { it.isNotBlank() }
        val now = System.currentTimeMillis()
        return StagingAssetDraft(
            sourceUri = uri.toString(),
            sourceType = when (uri.scheme) {
                "content" -> "saf"
                else -> "file"
            },
            sha256 = snapshot.sha256,
            sizeBytes = snapshot.sizeBytes,
            durationMs = embedded.durationMs.takeIf { it > 0L } ?: readDuration(uri),
            mimeType = getMimeType(uri),
            rawTitle = embeddedTitle ?: fileName,
            rawArtist = extractedArtist,
            rawAlbum = extractedAlbum,
            cleanedTitle = cleaner.clean(extractedTitle).takeIf { it.isNotBlank() },
            cleanedArtist = extractedArtist?.let(cleaner::clean)?.takeIf { it.isNotBlank() },
            cleanedAlbum = extractedAlbum?.let(cleaner::clean)?.takeIf { it.isNotBlank() },
            state = if (existing != null) StagingDraftState.DUPLICATE else StagingDraftState.PENDING,
            duplicateOf = existing?.id,
            createdAt = now,
            expiresAt = now + StagingAssetDraft.EXPIRY_MS,
            validationFailed = !headerValid
        )
    }

    fun confirm(draft: StagingAssetDraft): StagingAssetDraft = draft.asConfirmed()

    fun discard(draft: StagingAssetDraft): StagingAssetDraft = draft.asDiscarded()

    fun pending(drafts: List<StagingAssetDraft>): List<StagingAssetDraft> =
        drafts.filter { it.state == StagingDraftState.PENDING && !it.validationFailed }

    fun duplicates(drafts: List<StagingAssetDraft>): List<StagingAssetDraft> =
        drafts.filter { it.state == StagingDraftState.DUPLICATE }

    private fun hashSource(uri: Uri): SourceSnapshot? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var size = 0L
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                if (read > 0) {
                    digest.update(buffer, 0, read)
                    size += read
                }
            }
        }
        return SourceSnapshot(digest.digest().joinToString("") { "%02x".format(it) }, size)
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (column >= 0 && cursor.moveToFirst()) {
                cursor.getString(column)?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        }
    } catch (e: Exception) {
        null
    }

    private fun getMimeType(uri: Uri): String? = try {
        context.contentResolver.getType(uri)
    } catch (e: Exception) {
        null
    }

    private fun readDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                // El releaser puede fallar si el retriever nunca se inicializó.
            }
        }
    }

    private data class SourceSnapshot(val sha256: String, val sizeBytes: Long)
}
