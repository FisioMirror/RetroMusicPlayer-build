/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.service.staging

import android.content.Context
import android.net.Uri
import android.media.MediaExtractor
import android.media.MediaFormat

/**
 * Valida que un URI apunte a un archivo de audio leyendo su cabecera.
 *
 * - URIs `content://`: se abre un [ParcelFileDescriptor] vía
 *   [ContentResolver.openFileDescriptor] y se pasa a
 *   [MediaExtractor.setDataSource(FileDescriptor)] (disponible desde API 1).
 * - URIs `file://` o sin esquema: se usa [MediaExtractor.setDataSource(String)]
 *   (disponible desde API 1).
 *
 * No se usa [MediaExtractor.setDataSource(Context, Uri)] porque requiere API 28
 * y el minSdk del proyecto es 24, por lo que no hace falta [RequiresApi].
 */
object AudioHeaderValidator {

    fun validate(context: Context, uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            val sourceOk = when (uri.scheme) {
                "content" -> {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                        extractor.setDataSource(fd.fileDescriptor)
                        true
                    } ?: false
                }
                "file", null -> {
                    val path = uri.path ?: uri.toString()
                    extractor.setDataSource(path)
                    true
                }
                else -> false
            }
            if (!sourceOk) return false
            (0 until extractor.trackCount).any { index ->
                extractor.getTrackFormat(index)
                    .getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            }
        } catch (_: Exception) {
            false
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
