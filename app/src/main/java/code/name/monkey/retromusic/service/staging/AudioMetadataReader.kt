/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.staging

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

/** Metadatos reales embebidos en la cabecera del archivo (vacíos si no se pudieron leer). */
data class AudioMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long = 0L
)

/**
 * K1-K3 — Lee título, artista, álbum y duración del archivo usando [MediaMetadataRetriever].
 * La cabecera ya se valida con [AudioHeaderValidator] (MediaExtractor); este lector no lanza.
 */
object AudioMetadataReader {
    fun read(context: Context, uri: Uri): AudioMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            fun field(key: Int): String? = retriever.extractMetadata(key)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            AudioMetadata(
                title = field(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = field(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: field(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = field(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                durationMs = field(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L
            )
        } catch (_: Exception) {
            AudioMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }
}
