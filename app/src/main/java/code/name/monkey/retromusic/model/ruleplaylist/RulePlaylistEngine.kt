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
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.model.ruleplaylist

import code.name.monkey.retromusic.model.Song
import java.util.Locale

/**
 * G4 — Motor puro de evaluación de listas por reglas.
 *
 * Recibe la biblioteca ya cargada (nunca incluye el baúl: `RealRepository.allSongs()` sólo lee
 * la biblioteca pública) y devuelve las canciones que cumplen TODOS los filtros definidos,
 * ordenadas y limitadas según la regla. Sin efectos secundarios: se testea en JVM.
 */
object RulePlaylistEngine {

    fun evaluate(songs: List<Song>, rule: RulePlaylist): List<Song> {
        val filtered = songs.filter { matches(it, rule) }
        val sorted = when (rule.sort) {
            RuleSort.TITLE_ASC -> filtered.sortedWith(
                compareBy<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
            RuleSort.TITLE_DESC -> filtered.sortedWith(
                compareBy<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.reversed()
            )
            RuleSort.ARTIST_ASC -> filtered.sortedWith(
                compareBy<Song> { it.artistName.lowercase(Locale.ROOT) }
                    .thenBy { it.albumName.lowercase(Locale.ROOT) }
                    .thenBy { it.trackNumber }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            RuleSort.YEAR_NEWEST -> filtered.sortedWith(
                compareByDescending<Song> { it.year }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            RuleSort.YEAR_OLDEST -> filtered.sortedWith(
                compareBy<Song> { if (it.year <= 0) Int.MAX_VALUE else it.year }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            RuleSort.DURATION_ASC -> filtered.sortedBy { it.duration }
            RuleSort.DURATION_DESC -> filtered.sortedByDescending { it.duration }
            RuleSort.RECENTLY_MODIFIED -> filtered.sortedByDescending { it.dateModified }
        }
        return if (rule.limit > 0) sorted.take(rule.limit) else sorted
    }

    fun matches(song: Song, rule: RulePlaylist): Boolean {
        val text = rule.text.trim()
        if (text.isNotEmpty()) {
            val needle = text.lowercase(Locale.ROOT)
            val haystack = buildString {
                append(song.title).append(' ')
                append(song.artistName).append(' ')
                append(song.albumName).append(' ')
                append(song.albumArtist.orEmpty()).append(' ')
                append(song.composer.orEmpty())
            }.lowercase(Locale.ROOT)
            if (!haystack.contains(needle)) return false
        }
        if (rule.artist.isNotBlank()) {
            val needle = rule.artist.trim().lowercase(Locale.ROOT)
            if (!song.artistName.lowercase(Locale.ROOT).contains(needle)) return false
        }
        if (rule.album.isNotBlank()) {
            val needle = rule.album.trim().lowercase(Locale.ROOT)
            if (!song.albumName.lowercase(Locale.ROOT).contains(needle)) return false
        }
        rule.yearMin?.let { min ->
            if (song.year <= 0 || song.year < min) return false
        }
        rule.yearMax?.let { max ->
            if (song.year <= 0 || song.year > max) return false
        }
        rule.durationMinSec?.let { min ->
            if (song.duration < min.toLong() * 1000L) return false
        }
        rule.durationMaxSec?.let { max ->
            if (song.duration > max.toLong() * 1000L) return false
        }
        return true
    }
}
