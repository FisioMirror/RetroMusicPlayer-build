/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.util

import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/**
 * Informe de "salud de la biblioteca".
 *
 * Las métricas de metadatos/letra/portada leen las etiquetas del archivo en modo SOLO LECTURA
 * (`AudioFileIO.read(file).tag`; nunca `tagOrCreateDefault`) y las canciones del baúl privado
 * se excluyen antes de tocar disco (no se descifran ni se leen).
 *
 * @param totalSongs total de canciones de la biblioteca (sin el baúl privado).
 * @param missingYear canciones con `year` <= 0 según el modelo [Song].
 * @param duplicateCount copias sobrantes por título + artista normalizados a minúsculas.
 * @param missingMetadata sin título/artista/álbum/año/género completos en el tag.
 * @param missingLyrics sin letra embebida.
 * @param missingCover sin portada embebida.
 * @param missingGenre sin género en el tag.
 * @param missingBpm sin BPM en el tag (o <= 0).
 * @param unreadable archivos inexistentes/no legibles o con error al leer el tag.
 * @param dirtyTitleCount canciones cuyo título [TitleCleaner.clean] modificaría (sufijos
 * basura tipo "Official Video", "320K").
 * @param cleanDuplicateCount copias sobrantes por título limpio ([TitleCleaner]) + artista
 * normalizados a minúsculas.
 * @param versionCount canciones que [DjIaEngine.detectVersion] marcaría como versión
 * (Live/Acoustic/Remix/Instrumental).
 * @param dirtyTitleSamples hasta [MAX_HEALTH_SAMPLES] ejemplos "título → título limpio".
 * @param versionSamples hasta [MAX_HEALTH_SAMPLES] ejemplos "título — tipo de versión".
 * @param duplicateSamples hasta [MAX_HEALTH_SAMPLES] ejemplos "título — artista (× copias)".
 */
data class LibraryHealthReport(
    val totalSongs: Int = 0,
    val missingYear: Int = 0,
    val duplicateCount: Int = 0,
    val missingMetadata: Int = 0,
    val missingLyrics: Int = 0,
    val missingCover: Int = 0,
    val missingGenre: Int = 0,
    val missingBpm: Int = 0,
    val unreadable: Int = 0,
    val dirtyTitleCount: Int = 0,
    val cleanDuplicateCount: Int = 0,
    val versionCount: Int = 0,
    val dirtyTitleSamples: List<String> = emptyList(),
    val versionSamples: List<String> = emptyList(),
    val duplicateSamples: List<String> = emptyList(),
)

/** Tope de ejemplos por categoría en el informe (para no inflar memoria ni la UI). */
private const val MAX_HEALTH_SAMPLES = 10

/** Cada cuántas canciones se informa progreso al panel de salud de la biblioteca. */
private const val HEALTH_PROGRESS_STEP = 25

/**
 * Resumen puro (sin disco ni Android) de las métricas que dependen solo del modelo [Song].
 * Lo usa [scanLibraryHealth] y lo cubren los tests unitarios.
 */
data class LibrarySongSummary(
    val totalSongs: Int = 0,
    val missingYear: Int = 0,
    val duplicateCount: Int = 0,
    val dirtyTitleCount: Int = 0,
    val cleanDuplicateCount: Int = 0,
    val versionCount: Int = 0,
    val dirtyTitleSamples: List<String> = emptyList(),
    val versionSamples: List<String> = emptyList(),
    val duplicateSamples: List<String> = emptyList(),
)

/**
 * Calcula el resumen de salud a partir de la lista de canciones (ya sin el baúl privado).
 * No toca archivos, etiquetas ni base de datos.
 */
fun summarizeLibrarySongs(songs: List<Song>): LibrarySongSummary {
    val total = songs.size
    val missingYear = songs.count { it.year <= 0 }

    // Duplicados: mismo título + artista, normalizados a minúsculas.
    // duplicateCount = copias sobrantes (total menos claves distintas).
    val distinctKeys = songs.map { Pair(it.title.lowercase(), it.artistName.lowercase()) }.toSet()
    val duplicateCount = total - distinctKeys.size

    // Tareas DJ-D2/DJ-C2 sin tocar disco: títulos "sucios", duplicados por título limpio
    // y posibles versiones alternativas (Live/Acoustic/Remix/Instrumental).
    val dirtyTitleCount = songs.count { TitleCleaner.clean(it.title) != it.title }
    val cleanKeys = songs
        .map { Pair(TitleCleaner.clean(it.title).lowercase(), it.artistName.lowercase()) }
        .toSet()
    val cleanDuplicateCount = total - cleanKeys.size
    val versionCount = songs.count {
        DjIaEngine.detectVersion(it.title, it.albumName).label != "Original"
    }
    val dirtyTitleSamples = songs.mapNotNull { song ->
        val clean = TitleCleaner.clean(song.title)
        if (clean != song.title) "${song.title} → $clean" else null
    }.distinct().take(MAX_HEALTH_SAMPLES)
    val versionSamples = songs.mapNotNull { song ->
        val label = DjIaEngine.detectVersion(song.title, song.albumName).label
        if (label != "Original") "${song.title} — $label" else null
    }.distinct().take(MAX_HEALTH_SAMPLES)
    val duplicateSamples = songs
        .groupBy { Pair(it.title.lowercase(), it.artistName.lowercase()) }
        .filterValues { it.size > 1 }
        .values
        .take(MAX_HEALTH_SAMPLES)
        .map { group -> "${group.first().title} — ${group.first().artistName} (×${group.size})" }

    return LibrarySongSummary(
        totalSongs = total,
        missingYear = missingYear,
        duplicateCount = duplicateCount,
        dirtyTitleCount = dirtyTitleCount,
        cleanDuplicateCount = cleanDuplicateCount,
        versionCount = versionCount,
        dirtyTitleSamples = dirtyTitleSamples,
        versionSamples = versionSamples,
        duplicateSamples = duplicateSamples,
    )
}

/**
 * Escanea la biblioteca y devuelve un [LibraryHealthReport]. Solo lectura: no modifica tags,
 * archivos ni la base de datos. Cambia a [Dispatchers.IO] por su cuenta y es cancelable.
 *
 * @param context contexto de la app (se usa solo para identificar canciones del baúl privado).
 * @param songs lista de canciones ya cargada (p. ej. `songRepository.songs()`).
 * @param onProgress callback opcional con (procesadas, total); se invoca cada
 * [HEALTH_PROGRESS_STEP] canciones desde el hilo de IO.
 */
suspend fun scanLibraryHealth(
    context: Context,
    songs: List<Song>,
    onProgress: ((done: Int, total: Int) -> Unit)? = null
): LibraryHealthReport =
    withContext(Dispatchers.IO) {
        // Excluye canciones del baúl privado, igual que DjSessionActivity.scanLibraryHealth.
        val validSongs = songs.filterNot { song ->
            runCatching { VaultCryptoStore.isVaultFile(context, File(song.data)) }
                .getOrDefault(false)
        }
        val total = validSongs.size
        onProgress?.invoke(0, total)

        val summary = summarizeLibrarySongs(validSongs)

        var missingMetadata = 0
        var missingLyrics = 0
        var missingCover = 0
        var missingGenre = 0
        var missingBpm = 0
        var unreadable = 0

        for ((index, song) in validSongs.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (onProgress != null && index > 0 && index % HEALTH_PROGRESS_STEP == 0) {
                onProgress(index, total)
                yield()
            }
            val file = File(song.data)
            if (!file.isFile || !file.canRead()) {
                unreadable++
                continue
            }
            try {
                // Regla 9: lectura pura. `tag` (no `tagOrCreateDefault`) no crea ni modifica nada.
                val tag = AudioFileIO.read(file).tag
                if (tag == null) {
                    missingMetadata++
                    missingLyrics++
                    missingCover++
                    missingGenre++
                    missingBpm++
                    continue
                }
                val title = runCatching { tag.getFirst(FieldKey.TITLE) }.getOrNull()
                val artist = runCatching { tag.getFirst(FieldKey.ARTIST) }.getOrNull()
                val album = runCatching { tag.getFirst(FieldKey.ALBUM) }.getOrNull()
                val year = runCatching { tag.getFirst(FieldKey.YEAR) }.getOrNull()
                val genre = runCatching { tag.getFirst(FieldKey.GENRE) }.getOrNull()
                if (listOf(title, artist, album, year, genre).any { it.isNullOrBlank() }) {
                    missingMetadata++
                }
                if (genre.isNullOrBlank()) missingGenre++
                val bpm = runCatching { tag.getFirst(FieldKey.BPM) }.getOrNull()
                    ?.trim()?.toIntOrNull() ?: 0
                if (bpm <= 0) missingBpm++
                val lyrics = runCatching { tag.getFirst(FieldKey.LYRICS) }.getOrNull()
                if (lyrics.isNullOrBlank()) missingLyrics++
                if (runCatching { tag.firstArtwork }.getOrNull() == null) missingCover++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                unreadable++
            }
        }

        onProgress?.invoke(total, total)

        LibraryHealthReport(
            totalSongs = summary.totalSongs,
            missingYear = summary.missingYear,
            duplicateCount = summary.duplicateCount,
            missingMetadata = missingMetadata,
            missingLyrics = missingLyrics,
            missingCover = missingCover,
            missingGenre = missingGenre,
            missingBpm = missingBpm,
            unreadable = unreadable,
            dirtyTitleCount = summary.dirtyTitleCount,
            cleanDuplicateCount = summary.cleanDuplicateCount,
            versionCount = summary.versionCount,
            dirtyTitleSamples = summary.dirtyTitleSamples,
            versionSamples = summary.versionSamples,
            duplicateSamples = summary.duplicateSamples,
        )
    }
