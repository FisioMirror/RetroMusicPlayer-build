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
package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.repository.hasHighConfidenceArtistMismatch

/**
 * Detección en lote de discrepancias de artista (A2).
 *
 * 100 % puro y determinista: sin Android, sin Room, sin red. Solo combina el catálogo
 * local ([Song]) con los resultados de identificación ([IdentifiedTrack]) y aplica
 * [hasHighConfidenceArtistMismatch] para decidir si hay una posible discrepancia.
 *
 * Decisiones de diseño:
 * - No toca etiquetas: solo detecta. La escritura la decide el usuario, fila a fila,
 *   desde la UI ([ArtistMismatchActivity]). Nunca hay guardado automático.
 * - Orden determinista: score descendente, luego songId ascendente (estable y
 *   reproducible entre escaneos).
 * - Las canciones sin título o sin artista actual nunca se marcan: no hay base para
 *   comparar ni artista a quién atribuir.
 */
data class ArtistMismatch(
    val songId: Long,
    val path: String,
    val title: String,
    val currentArtist: String,
    val suggestedArtist: String,
    val score: Float
)

/**
 * Detecta discrepancias de artista entre la biblioteca y los tracks identificados.
 *
 * @param pairs cada entrada es una canción de la biblioteca con su track identificado
 *              (mismo orden que la lista de entrada).
 * @return lista de [ArtistMismatch] ordenada por score desc y luego songId asc.
 */
fun collect(pairs: List<Pair<Song, IdentifiedTrack>>): List<ArtistMismatch> =
    pairs
        .filter { (song, identified) ->
            val title = song.title
            val artist = song.artistName
            title.isNotBlank() && artist.isNotBlank() &&
                hasHighConfidenceArtistMismatch(title, artist, identified)
        }
        .map { (song, identified) ->
            ArtistMismatch(
                songId = song.id,
                path = song.data,
                title = song.title,
                currentArtist = song.artistName,
                suggestedArtist = identified.artist ?: song.artistName,
                score = identified.score
            )
        }
        .sortedWith(compareBy<ArtistMismatch>({ -it.score }, { it.songId }))
