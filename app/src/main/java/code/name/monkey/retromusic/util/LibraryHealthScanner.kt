/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package code.name.monkey.retromusic.util

import android.content.Context
import java.io.File
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Informe de "salud de la biblioteca" calculado **exclusivamente sobre los campos del modelo
 * [Song]**.
 *
 * No lee etiquetas de audio ni toca el disco: se basa únicamente en los datos ya cargados en
 * memoria (título, artista, año). Las métricas que requerirían leer tags de archivo
 * (portada, letra, género, BPM) no son campos de [Song] y, por la regla 9 (solo lectura, sin
 * nuevas dependencias ni E/S de disco), se omiten intencionalmente.
 *
 * @param totalSongs total de canciones de la biblioteca (después de excluir el baúl privado).
 * @param missingYear canciones sin año (campo `year` <= 0).
 * @param duplicateCount copias duplicadas por título + artista, normalizados a minúsculas.
 */
data class LibraryHealthReport(
    val totalSongs: Int = 0,
    val missingYear: Int = 0,
    val duplicateCount: Int = 0,
)

/**
 * Escanea la biblioteca y devuelve un [LibraryHealthReport].
 *
 * La ejecución es apta para corrutinas: llámala desde
 * `withContext(Dispatchers.IO)` (o dentro de un `lifecycleScope.launch` que haga ese cambio de
 * hilo). No modifica tags, archivos ni DB.
 *
 * @param context contexto de la app (se usa solo para identificar canciones del baúl privado).
 * @param songs lista de canciones ya cargada (p. ej. `songRepository.songs()`).
 */
suspend fun scanLibraryHealth(context: Context, songs: List<Song>): LibraryHealthReport =
    withContext(Dispatchers.IO) {
        // Excluye canciones del baúl privado, igual que DjSessionActivity.scanLibraryHealth.
        val validSongs = songs.filterNot { song ->
            runCatching { VaultCryptoStore.isVaultFile(context, File(song.data)) }
                .getOrDefault(false)
        }

        val total = validSongs.size
        val missingYear = validSongs.count { it.year <= 0 }

        // Duplicados: mismo título + artista, normalizados a minúsculas.
        // duplicateCount = copias sobrantes (total menos claves distintas).
        val distinctKeys =
            validSongs.map { Pair(it.title.lowercase(), it.artistName.lowercase()) }.toSet()
        val duplicateCount = total - distinctKeys.size

        LibraryHealthReport(total, missingYear, duplicateCount)
    }
