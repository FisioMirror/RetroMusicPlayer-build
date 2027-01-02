/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/**
 * N2/Y1 — Publica el archivo descargado para que aparezca en la biblioteca de
 * RetroMusicPlayer (que lee de MediaStore) y en otros reproductores.
 *
 * - Android 10+ (API 29): inserta en MediaStore con `IS_PENDING=1` → copia el audio →
 *   `IS_PENDING=0` en `Music/RetroMusic/`, y borra el temporal de la caché (sin duplicar).
 * - Android 9 o anterior (o si el usuario guardó en una carpeta propia): `MediaScannerConnection`.
 */
object YouTubeLibraryScanner {
    const val SCAN_TIMEOUT_MS = 10_000L
    val RELATIVE_FOLDER = "${Environment.DIRECTORY_MUSIC}/RetroMusic/"

    /**
     * Publica [file] en la biblioteca.
     *
     * @param keepOriginal true cuando el archivo se guardó en una carpeta elegida por el usuario
     *   o en almacenamiento externo legacy: no se borra.
     * @return true si quedó indexado en MediaStore/escáner.
     */
    suspend fun publish(
        context: Context,
        file: File,
        mimeType: String,
        keepOriginal: Boolean
    ): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !keepOriginal) {
            publishToMediaStore(context, file, mimeType)
        } else {
            scan(context, file, mimeType)
        }
    }

    /** Escaneo clásico con [MediaScannerConnection] (API < 29 o carpeta personalizada). */
    suspend fun scan(context: Context, file: File, mimeType: String): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        return withTimeoutOrNull(SCAN_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    arrayOf(file.absolutePath),
                    arrayOf(mimeType)
                ) { _, uri ->
                    if (continuation.isActive) {
                        continuation.resume(uri != null)
                    }
                }
            }
        } ?: false
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun publishToMediaStore(
        context: Context,
        file: File,
        mimeType: String
    ): Boolean = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, RELATIVE_FOLDER)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: return@withContext false
        try {
            val copied = resolver.openOutputStream(uri, "w")?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
                true
            } ?: false
            if (!copied) throw IOException("No se pudo escribir en MediaStore")
            val published = resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                null,
                null
            )
            if (published <= 0) throw IOException("No se pudo publicar en MediaStore")
            file.delete()
            true
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }
}
