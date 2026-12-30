/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */

package code.name.monkey.retromusic.service.tagflow

import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import org.jaudiotagger.tag.FieldKey

/**
 * Backup/undo portátil de SOLO etiquetas (JSON local, sin nube, sin ZIP, sin baúl privado).
 *
 * Regla 8: el baúl privado nunca entra al backup. [VaultCryptoStore.isVaultFile] se usa tanto
 * en exportación como en restauración para excluir pistas del baúl.
 *
 * Las funciones de I/O están marcadas como suspensivas y corren en [Dispatchers.IO].
 */
class TagBackupRepository(
    context: Context,
    private val snapshotStore: TagSnapshotStore = TagSnapshotStore(context)
) {

    /** Último fallo de decodificación de importación (solo motivo; para mostrarlo al usuario). */
    var lastFailure: TagBackupDecodeResult? = null
        private set

    /** Último backup decodificado con éxito en una vista previa o restauración (para usarlo en el diálogo). */
    var lastBackup: TagBackup? = null
        private set

    /** Snapshots de tags previos a la última restauración aplicada (para [undoLastRestore]). */
    var lastUndo: List<TagSnapshot>? = null
        private set

    /** Fallos de la última restauración aplicada (ruta + motivo). */
    var lastRestoreFailures: List<RestoreFailure> = emptyList()
        private set

    /** Si hay una restauración previa que se pueda deshacer. */
    val undoAvailable: Boolean
        get() = lastUndo?.isNotEmpty() == true

    suspend fun reloadUndoState(): Int = withContext(Dispatchers.IO) {
        lastUndo = snapshotStore.latest()
        lastUndo?.size ?: 0
    }

    /** Lectura y escritura de texto por URI de SAF, tope 50 MB, sin archivo parcial. */

    /**
     * Exporta solo las etiquetas de [songs] a un JSON en el URI de SAF [uri].
     * Descarta pistas del baúl privado y rutas no sanas; devuelve la cantidad exportada.
     */
    suspend fun exportToUri(context: Context, uri: Uri, songs: List<Song>): Int =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(EXPORT_TIMEOUT_MS) {
                val validSongs = validBackupSongs(context, songs)
                val backup = TagBackup(count = validSongs.size, songs = validSongs)
                writeTextToUri(context, uri, encode(backup))
                validSongs.size
            } ?: throw IOException("La exportación de etiquetas agotó el tiempo de espera")
        }

    /**
     * G7 — Igual que [exportToUri] pero escribe el JSON en un archivo propio de la app
     * (usado por `BackupHelper` para incluirlo como entrada del ZIP de backup).
     * Regla 8: descarta pistas del baúl privado antes de exportar.
     */
    suspend fun exportToFile(context: Context, file: File, songs: List<Song>): Int =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(EXPORT_TIMEOUT_MS) {
                val validSongs = validBackupSongs(context, songs)
                val backup = TagBackup(count = validSongs.size, songs = validSongs)
                file.parentFile?.mkdirs()
                file.writeText(encode(backup), StandardCharsets.UTF_8)
                validSongs.size
            } ?: throw IOException("La exportación de etiquetas agotó el tiempo de espera")
        }

    /**
     * G7 — Restaura etiquetas desde el texto JSON de un backup (entrada `data/tags.json` del
     * ZIP de [BackupHelper]). Aplica las mismas reglas que [restoreFromUri]: valida, guarda
     * snapshots para undo, descarta el baúl y no borra archivos inexistentes.
     */
    suspend fun importFromText(context: Context, text: String): RestoreReport =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
                when (val decoded = decode(text)) {
                    is TagBackupDecodeResult.Invalid -> {
                        lastFailure = decoded
                        RestoreReport(0, 0, 0, false)
                    }
                    is TagBackupDecodeResult.Success -> {
                        lastFailure = null
                        restoreDecoded(context, decoded.backup)
                    }
                }
            } ?: throw IOException("La restauración de etiquetas agotó el tiempo de espera")
        }

    private fun validBackupSongs(context: Context, songs: List<Song>): List<TagBackupSong> =
        songs.asSequence()
            .filter { !VaultCryptoStore.isVaultFile(context, File(it.data)) }
            .map { songToBackupSong(it) }
            .mapNotNull { sanitizeSong(it) }
            .take(TAG_BACKUP_MAX_SONGS)
            .toList()

    /**
     * Importa un backup de etiquetas desde el URI de SAF [uri] solo para vista previa:
     * decodifica y valida, sin aplicar nada. Se usa antes de pedir confirmación al usuario.
     */
    suspend fun previewRestore(context: Context, uri: Uri): TagBackupDecodeResult =
        withContext(Dispatchers.IO) {
            val text = readTextFromUriLimited(context, uri)
            val result = decode(text)
            lastFailure = if (result is TagBackupDecodeResult.Invalid) result else null
            if (result is TagBackupDecodeResult.Success) lastBackup = result.backup
            result
        }

    /**
     * Restaura etiquetas desde el URI de SAF [uri].
     *
     * 1. Decodifica y valida el JSON (límite 50 MB, máx 20 000 canciones).
     * 2. Descarta pistas del baúl privado ([skippedVault]) y archivos ya inexistentes ([failed]).
     * 3. Para cada archivo existente: snapshot de solo lectura de las etiquetas actuales
     *    ([TagSnapshotCapture.capture]) y escritura de las nuevas con [TagWriter.writeTagFields].
     *    NO se borra nada.
     * 4. Si se restauró ≥ 1 archivo, guarda los snapshots para [undoLastRestore].
     */
    suspend fun restoreFromUri(context: Context, uri: Uri): RestoreReport =
        withContext(Dispatchers.IO) {
            withTimeoutOrNull(RESTORE_TIMEOUT_MS) {
                runCatching {
                    val text = readTextFromUriLimited(context, uri)
                    val decoded = decode(text)
                    when (decoded) {
                        is TagBackupDecodeResult.Invalid -> {
                            lastFailure = decoded
                            return@runCatching RestoreReport(0, 0, 0, false)
                        }
                        is TagBackupDecodeResult.Success -> {
                            lastFailure = null
                            restoreDecoded(context, decoded.backup)
                        }
                    }
                }.getOrElse {
                    lastFailure = null
                    RestoreReport(0, 0, 0, false)
                }
            } ?: throw IOException("La restauración de etiquetas agotó el tiempo de espera")
        }

    /**
     * Deshace la última restauración: reaplica los snapshots guardados y los descarta.
     * Devuelve cuántos archivos se restauraron a sus etiquetas previas (0 si no hay nada).
     */
    suspend fun undoLastRestore(context: Context): Int =
        withContext(Dispatchers.IO) {
            val snapshots = lastUndo ?: snapshotStore.latest()
            if (snapshots.isEmpty()) {
                lastUndo = emptyList()
                return@withContext 0
            }
            val remaining = mutableListOf<TagSnapshot>()
            var restored = 0
            for (snapshot in snapshots) {
                if (snapshot.artworkCaptured && snapshot.artworkBytes() == null) {
                    remaining += snapshot
                    continue
                }
                val file = File(snapshot.path)
                if (!file.exists() || VaultCryptoStore.isVaultFile(context, file)) {
                    remaining += snapshot
                    continue
                }
                val info = code.name.monkey.retromusic.model.AudioTagInfo(
                    filePaths = listOf(snapshot.path),
                    fieldKeyValueMap = snapshot.standardValues(),
                    artworkInfo = null,
                    replayGainExtraValues = snapshot.replayGainValues(),
                    replayGainDeleteMissing = true,
                    extraFieldValues = snapshot.extraValues(),
                    extraFieldDeleteMissing = true,
                    artworkBytes = snapshot.artworkBytes(),
                    artworkMimeTypes = snapshot.artworkMimeTypes(),
                    artworkReplace = snapshot.artworkCaptured
                )
                if (TagWriter.writeTagsToFiles(context, info)) {
                    restored++
                } else {
                    remaining += snapshot
                }
            }
            lastUndo = remaining
            if (remaining.isEmpty()) {
                snapshotStore.clear()
            } else {
                snapshotStore.save(remaining)
            }
            lastRestoreFailures = emptyList()
            restored
        }

    /* ============================ implementación privada ============================ */

    private suspend fun restoreDecoded(context: Context, backup: TagBackup): RestoreReport {
        var restored = 0
        var failed = 0
        var skippedVault = 0
        val failures = mutableListOf<RestoreFailure>()
        val plan = mutableListOf<Pair<TagBackupSong, TagSnapshot>>()

        for (song in backup.songs) {
            val file = File(song.path)
            if (VaultCryptoStore.isVaultFile(context, file)) {
                skippedVault++
                continue
            }
            if (!file.exists()) {
                failed++
                failures += RestoreFailure(song.path, "El archivo ya no existe en el dispositivo")
                continue
            }
            val previous = TagSnapshotCapture.capture(file)
            if (previous == null) {
                failed++
                failures += RestoreFailure(song.path, "No se pudo leer la etiqueta actual")
                continue
            }
            plan += song to previous
        }

        if (plan.isNotEmpty() && !snapshotStore.save(plan.map { it.second })) {
            failed += plan.size
            plan.forEach { failures += RestoreFailure(it.first.path, "No se pudo guardar el backup previo") }
            lastRestoreFailures = failures.toList()
            return RestoreReport(0, failed, skippedVault, undoAvailable)
        }

        val snapshots = mutableListOf<TagSnapshot>()
        for ((song, previous) in plan) {
            val ok = TagWriter.writeTagFields(context, File(song.path), fieldsDe(song))
            if (ok) {
                restored++
                snapshots += previous
            } else {
                failed++
                failures += RestoreFailure(song.path, "No se pudo escribir la etiqueta")
            }
        }

        lastRestoreFailures = failures.toList()
        if (restored > 0) {
            lastUndo = snapshots.toList()
            snapshotStore.save(snapshots)
        }
        return RestoreReport(
            restored = restored,
            failed = failed,
            skippedVault = skippedVault,
            undoAvailable = lastUndo?.isNotEmpty() == true
        )
    }

    /** Mapea una [TagBackupSong] al mapa de campos que [TagWriter] escribe. */
    private fun fieldsDe(song: TagBackupSong): Map<FieldKey, String> {
        return mapOf(
            FieldKey.TITLE to song.title,
            FieldKey.ARTIST to song.artist,
            FieldKey.ALBUM to song.album,
            FieldKey.ALBUM_ARTIST to song.albumArtist,
            FieldKey.COMPOSER to song.composer,
            FieldKey.YEAR to if (song.year > 0) song.year.toString() else "",
            FieldKey.GENRE to song.genre,
            FieldKey.TRACK to if (song.trackNumber > 0) song.trackNumber.toString() else ""
        )
    }

    private fun songToBackupSong(song: Song): TagBackupSong {
        // Nota: Song no expone género; se deja vacío y la restauración no toca ese campo.
        return TagBackupSong(
            path = song.data,
            title = song.title,
            artist = song.artistName,
            album = song.albumName,
            albumArtist = song.albumArtist ?: "",
            composer = song.composer ?: "",
            year = song.year,
            genre = "",
            trackNumber = song.trackNumber
        )
    }

    private suspend fun readTextFromUriLimited(
        context: Context,
        uri: Uri,
        maxBytes: Int = MAX_JSON_BYTES
    ): String =
        withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("No se pudo abrir el URI para lectura")
            input.use { stream ->
                val buffer = ByteArray(8192)
                val output = ByteArrayOutputStream()
                var total = 0L
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) {
                        throw IOException("El archivo de backup excede el límite de ${maxBytes / 1024} KB")
                    }
                    output.write(buffer, 0, count)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }
        }

    private suspend fun writeTextToUri(context: Context, uri: Uri, text: String) =
        withContext(Dispatchers.IO) {
            val out = context.contentResolver.openOutputStream(uri)
                ?: throw IOException("No se pudo abrir el URI para escritura")
            OutputStreamWriter(out, StandardCharsets.UTF_8).use { writer ->
                writer.write(text)
                writer.flush()
            }
        }

    private companion object {
        private const val MAX_JSON_BYTES = 50 * 1024 * 1024 // 50 MB (Int: 52.428.800 < Int.MAX)
        private const val RESTORE_TIMEOUT_MS = 3L * 60 * 1000 // 3 min
        private const val EXPORT_TIMEOUT_MS = 3L * 60 * 1000 // 3 min
    }
}

/** Resultado de una restauración de etiquetas. */
data class RestoreReport(
    val restored: Int,
    val failed: Int,
    val skippedVault: Int,
    val undoAvailable: Boolean
)

/** Fallo de restauración de un único archivo. */
data class RestoreFailure(val path: String, val reason: String)
