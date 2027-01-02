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
 */
package code.name.monkey.retromusic.service.staging

import java.io.File
import java.security.MessageDigest

/** Estado de un borrador de ingesta en el staging. */
enum class StagingDraftState {
    /** Recién creado, sin validar. */
    PENDING,
    /** Validado (archivo leíble, hash calculado). */
    VALIDATED,
    /** Detectado como duplicado de una canción existente. */
    DUPLICATE,
    /** Confirmado por el usuario para guardar. */
    CONFIRMED,
    /** Descartado por el usuario. */
    DISCARDED,
    /** Ya guardado en la biblioteca o baúl. */
    SAVED,
    /** Expirado por tiempo (borrador abandonado). */
    EXPIRED
}

/**
 * Borrador temporal de una canción en proceso de ingesta (K1–K3 / N3).
 *
 * Se usa como puente entre obtener un archivo (archivo suelto, carpeta SAF,
 * descarga de YouTube, etc.) y guardarlo definitivamente en la biblioteca
 * o el baúl. Permite al usuario revisar metadatos, detectar duplicados
 * y elegir el destino antes de confirmar.
 *
 * Los borradores expiran automáticamente tras [EXPIRY_MS] para no dejar
 * archivos huérfanos si el usuario abandona la importación.
 */
data class StagingAssetDraft(
    /** URI de origen del archivo (SAF document, file path, youtube id, etc.). */
    val sourceUri: String,
    /** Tipo de origen: "file", "saf", "youtube". */
    val sourceType: String,
    /** SHA-256 del contenido del archivo (para dedup por contenido). */
    val sha256: String,
    /** Tamaño en bytes del archivo origen. */
    val sizeBytes: Long,
    /** Duración en milisegundos (0 si no se pudo leer). */
    val durationMs: Long,
    /** MIME type / códec del archivo (ej. "audio/mpeg", "audio/wav"). */
    val mimeType: String?,
    /** Título crudo tal como viene del archivo (sin limpiar). */
    val rawTitle: String,
    /** Artista crudo tal como viene del archivo. */
    val rawArtist: String?,
    /** Álbum crudo tal como viene del archivo. */
    val rawAlbum: String?,
    /** Título limpio tras pasar por TitleCleaner (puede ser null si aún no se limpió). */
    val cleanedTitle: String?,
    /** Artista limpio (puede ser null). */
    val cleanedArtist: String?,
    /** Álbum limpio (puede ser null). */
    val cleanedAlbum: String?,
    /** Estado actual del borrador. */
    val state: StagingDraftState,
    /** Id de la canción duplicada si se encontró una (null si no es duplicado). */
    val duplicateOf: Long?,
    /** Momento de creación en epoch-millis. */
    val createdAt: Long,
    /** Momento de expiración en epoch-millis. Después de esto se considera expirado. */
    val expiresAt: Long,
    /** Indica que el origen no se pudo leer y el borrador no debe importarse. */
    val validationFailed: Boolean = false
) {

    companion object {
        /** Borradores expiran tras 24 horas si no se confirman ni descartan. */
        const val EXPIRY_MS: Long = 24L * 60 * 60 * 1000

        /** Crea un borrador a partir de un archivo local. */
        fun fromFile(
            file: File,
            sha256: String,
            rawTitle: String,
            rawArtist: String? = null,
            rawAlbum: String? = null,
            durationMs: Long = 0L,
            mimeType: String? = null
        ): StagingAssetDraft {
            val now = System.currentTimeMillis()
            return StagingAssetDraft(
                sourceUri = file.absolutePath,
                sourceType = "file",
                sha256 = sha256,
                sizeBytes = file.length(),
                durationMs = durationMs,
                mimeType = mimeType,
                rawTitle = rawTitle,
                rawArtist = rawArtist,
                rawAlbum = rawAlbum,
                cleanedTitle = null,
                cleanedArtist = null,
                cleanedAlbum = null,
                state = StagingDraftState.PENDING,
                duplicateOf = null,
                createdAt = now,
                expiresAt = now + EXPIRY_MS
            )
        }

        /** Crea un borrador a partir de un URI SAF. */
        fun fromUri(
            uri: String,
            sha256: String,
            sizeBytes: Long,
            rawTitle: String,
            rawArtist: String? = null,
            rawAlbum: String? = null,
            durationMs: Long = 0L,
            mimeType: String? = null
        ): StagingAssetDraft {
            val now = System.currentTimeMillis()
            return StagingAssetDraft(
                sourceUri = uri,
                sourceType = "saf",
                sha256 = sha256,
                sizeBytes = sizeBytes,
                durationMs = durationMs,
                mimeType = mimeType,
                rawTitle = rawTitle,
                rawArtist = rawArtist,
                rawAlbum = rawAlbum,
                cleanedTitle = null,
                cleanedArtist = null,
                cleanedAlbum = null,
                state = StagingDraftState.PENDING,
                duplicateOf = null,
                createdAt = now,
                expiresAt = now + EXPIRY_MS
            )
        }

        /** Calcula el SHA-256 de un archivo. */
        fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                var read: Int
                while (true) {
                    read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }

    /** true si el borrador expiró y ya no debe usarse. */
    fun isExpired(): Boolean = System.currentTimeMillis() > expiresAt

    /** Devuelve una copia con el estado actualizado a validado. */
    fun asValidated(): StagingAssetDraft = copy(state = StagingDraftState.VALIDATED)

    /** Devuelve una copia marcada como duplicada de otra canción. */
    fun asDuplicateOf(existingSongId: Long): StagingAssetDraft =
        copy(state = StagingDraftState.DUPLICATE, duplicateOf = existingSongId)

    /** Devuelve una copia marcada como confirmada por el usuario. */
    fun asConfirmed(): StagingAssetDraft = copy(state = StagingDraftState.CONFIRMED)

    /** Devuelve una copia marcada como descartada. */
    fun asDiscarded(): StagingAssetDraft = copy(state = StagingDraftState.DISCARDED)

    /** Devuelve una copia marcada como guardada. */
    fun asSaved(): StagingAssetDraft = copy(state = StagingDraftState.SAVED)

    /** Devuelve una copia con los metadatos limpiados. */
    fun withCleanedMetadata(
        cleanedTitle: String?,
        cleanedArtist: String?,
        cleanedAlbum: String?
    ): StagingAssetDraft =
        copy(
            cleanedTitle = cleanedTitle,
            cleanedArtist = cleanedArtist,
            cleanedAlbum = cleanedAlbum
        )
}