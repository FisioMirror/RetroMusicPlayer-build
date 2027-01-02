/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package code.name.monkey.retromusic.service.voice

import java.text.Normalizer
import java.util.Locale

/**
 * Pedido de búsqueda por voz (Android Auto, Asistente, "Ok Google, pon X en Retro").
 *
 * Android entrega `query` en texto libre y, a veces, extras estructurados
 * (`EXTRA_MEDIA_FOCUS`, `EXTRA_MEDIA_ARTIST`, ...). Este parser combina ambos: los extras mandan
 * y el texto libre completa lo que falte ("Despacito de Luis Fonsi", "música de Shakira",
 * "álbum Thriller", "playlist para correr", "algo de rock en aleatorio").
 *
 * Es código puro (sin Android) para poder testearlo en JVM.
 */
data class VoiceSearchQuery(
    val focus: Focus,
    val text: String = "",
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val playlist: String? = null,
    val shuffle: Boolean = false,
) {
    enum class Focus { ANY, SONG, ARTIST, ALBUM, GENRE, PLAYLIST }

    val isGeneric: Boolean
        get() = focus == Focus.ANY && text.isBlank() && title == null && artist == null &&
            album == null && genre == null && playlist == null

    companion object {

        private val leadingVerbs = listOf(
            "ok google", "hey google", "oye google", "play", "pon", "poné", "pone", "ponme",
            "ponga", "reproduce", "reproducí", "reproducir", "escuchar", "quiero escuchar",
            "toca", "tocá", "listen to", "put on", "start", "inicia", "iniciá",
        )
        private val shuffleWords = listOf(
            "en aleatorio", "aleatorio", "aleatoria", "al azar", "en modo aleatorio",
            "mezclado", "mezclada", "shuffle", "shuffled", "on shuffle", "random",
        )
        private val trailingNoise = listOf(
            "en retro music", "en retro", "on retro music", "on retro", "por favor", "please",
        )
        private val artistPrefixes = listOf(
            "música de", "musica de", "canciones de", "temas de", "algo de", "lo de",
            "music by", "songs by", "something by", "el artista", "la artista", "artista",
            "artist",
        )
        private val albumPrefixes = listOf("el álbum", "el album", "álbum", "album", "disco", "the album")
        private val genrePrefixes = listOf("género", "genero", "genre", "música", "musica", "music")
        private val playlistPrefixes = listOf(
            "la playlist", "mi playlist", "playlist", "la lista", "mi lista", "lista",
            "my playlist", "the playlist",
        )
        private val songPrefixes = listOf("la canción", "la cancion", "canción", "cancion", "the song", "song", "el tema", "tema")
        private val bySeparators = listOf(" de ", " by ", " - ", " del ")

        fun parse(
            query: String?,
            focus: Focus = Focus.ANY,
            extraTitle: String? = null,
            extraArtist: String? = null,
            extraAlbum: String? = null,
            extraGenre: String? = null,
            extraPlaylist: String? = null,
        ): VoiceSearchQuery {
            var text = query.orEmpty().trim().lowercase(Locale.ROOT)
            text = stripLeading(text, leadingVerbs)
            var shuffle = false
            for (word in shuffleWords.sortedByDescending { it.length }) {
                if (containsWord(text, word)) {
                    shuffle = true
                    text = removeWord(text, word)
                }
            }
            text = stripTrailing(text, trailingNoise).trim(' ', ',', '.')

            val base = VoiceSearchQuery(
                focus = focus,
                text = text,
                title = extraTitle.clean(),
                artist = extraArtist.clean(),
                album = extraAlbum.clean(),
                genre = extraGenre.clean(),
                playlist = extraPlaylist.clean(),
                shuffle = shuffle,
            )
            if (text.isBlank()) return base
            if (focus != Focus.ANY) {
                return when (focus) {
                    Focus.ARTIST -> base.copy(artist = base.artist ?: stripLeading(text, artistPrefixes))
                    Focus.ALBUM -> base.copy(album = base.album ?: stripLeading(text, albumPrefixes))
                    Focus.GENRE -> base.copy(genre = base.genre ?: stripLeading(text, genrePrefixes))
                    Focus.PLAYLIST -> base.copy(playlist = base.playlist ?: stripLeading(text, playlistPrefixes))
                    Focus.SONG -> splitTitleArtist(stripLeading(text, songPrefixes), base)
                    Focus.ANY -> base
                }
            }
            startsWithAny(text, playlistPrefixes)?.let {
                return base.copy(focus = Focus.PLAYLIST, playlist = text.removePrefix(it).trim().ifEmpty { null })
            }
            startsWithAny(text, albumPrefixes)?.let {
                return splitAlbum(text.removePrefix(it).trim(), base)
            }
            startsWithAny(text, artistPrefixes)?.let {
                return base.copy(focus = Focus.ARTIST, artist = text.removePrefix(it).trim().ifEmpty { null })
            }
            startsWithAny(text, songPrefixes)?.let {
                return splitTitleArtist(text.removePrefix(it).trim(), base.copy(focus = Focus.SONG))
            }
            return splitTitleArtist(text, base)
        }

        private fun splitAlbum(rest: String, base: VoiceSearchQuery): VoiceSearchQuery {
            for (separator in bySeparators) {
                val index = rest.lastIndexOf(separator)
                if (index > 0) {
                    return base.copy(
                        focus = Focus.ALBUM,
                        album = rest.substring(0, index).trim(),
                        artist = base.artist ?: rest.substring(index + separator.length).trim(),
                    )
                }
            }
            return base.copy(focus = Focus.ALBUM, album = rest)
        }

        /** "despacito de luis fonsi" → título + artista; si no hay separador, queda texto libre. */
        private fun splitTitleArtist(rest: String, base: VoiceSearchQuery): VoiceSearchQuery {
            for (separator in bySeparators) {
                val index = rest.lastIndexOf(separator)
                if (index > 0 && index + separator.length < rest.length) {
                    return base.copy(
                        focus = if (base.focus == Focus.ANY) Focus.SONG else base.focus,
                        text = rest,
                        title = base.title ?: rest.substring(0, index).trim(),
                        artist = base.artist ?: rest.substring(index + separator.length).trim(),
                    )
                }
            }
            return base.copy(text = rest, title = base.title ?: rest.takeIf { base.focus == Focus.SONG })
        }

        private fun String?.clean(): String? = this?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

        private fun startsWithAny(text: String, prefixes: List<String>): String? =
            prefixes.sortedByDescending { it.length }.firstOrNull { text == it || text.startsWith("$it ") }

        private fun stripLeading(text: String, prefixes: List<String>): String {
            var result = text.trim()
            var changed = true
            while (changed) {
                changed = false
                startsWithAny(result, prefixes)?.let {
                    result = result.removePrefix(it).trim()
                    changed = true
                }
            }
            return result
        }

        private fun stripTrailing(text: String, suffixes: List<String>): String {
            var result = text.trim()
            for (suffix in suffixes.sortedByDescending { it.length }) {
                if (result.endsWith(" $suffix")) result = result.removeSuffix(suffix).trim()
            }
            return result
        }

        private fun containsWord(text: String, word: String): Boolean =
            Regex("(^|\\s)${Regex.escape(word)}(\\s|$)").containsMatchIn(text)

        private fun removeWord(text: String, word: String): String =
            text.replace(Regex("(^|\\s)${Regex.escape(word)}(?=\\s|$)"), " ")
                .replace(Regex("\\s+"), " ").trim()

        /** Normaliza para comparar: minúsculas, sin tildes ni signos. */
        fun normalize(value: String?): String {
            if (value.isNullOrBlank()) return ""
            val decomposed = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            return decomposed.replace(Regex("\\p{M}+"), "")
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()
        }
    }
}

/**
 * Ordena candidatos por similitud con el pedido. Genérico para no depender de `Song` en tests:
 * el llamador indica cómo leer título, artista y álbum.
 */
class VoiceSearchRanker<T>(
    private val title: (T) -> String?,
    private val artist: (T) -> String?,
    private val album: (T) -> String?,
) {

    fun rank(query: VoiceSearchQuery, candidates: List<T>, minScore: Int = 1): List<T> {
        val wantedTitle = VoiceSearchQuery.normalize(query.title)
        val wantedArtist = VoiceSearchQuery.normalize(query.artist)
        val wantedAlbum = VoiceSearchQuery.normalize(query.album)
        val freeText = VoiceSearchQuery.normalize(query.text)
        if (wantedTitle.isEmpty() && wantedArtist.isEmpty() && wantedAlbum.isEmpty() && freeText.isEmpty()) {
            return candidates
        }
        return candidates
            .map { it to score(it, wantedTitle, wantedArtist, wantedAlbum, freeText) }
            .filter { it.second >= minScore }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    fun score(
        item: T,
        wantedTitle: String,
        wantedArtist: String,
        wantedAlbum: String,
        freeText: String,
    ): Int {
        val t = VoiceSearchQuery.normalize(title(item))
        val ar = VoiceSearchQuery.normalize(artist(item))
        val al = VoiceSearchQuery.normalize(album(item))
        var score = 0
        if (wantedTitle.isNotEmpty()) score += fieldScore(t, wantedTitle, 100, 60)
        if (wantedArtist.isNotEmpty()) {
            val artistScore = fieldScore(ar, wantedArtist, 50, 30)
            // Si se pidió un artista y no coincide, la pista no sirve aunque el título sí.
            if (artistScore == 0) return 0
            score += artistScore
        }
        if (wantedAlbum.isNotEmpty()) {
            val albumScore = fieldScore(al, wantedAlbum, 40, 25)
            if (albumScore == 0 && wantedTitle.isEmpty()) return 0
            score += albumScore
        }
        if (wantedTitle.isEmpty() && wantedArtist.isEmpty() && wantedAlbum.isEmpty() && freeText.isNotEmpty()) {
            score += maxOf(
                fieldScore(t, freeText, 90, 50),
                fieldScore(ar, freeText, 70, 35),
                fieldScore(al, freeText, 60, 30),
                tokenScore("$t $ar $al", freeText),
            )
        }
        return score
    }

    private fun fieldScore(value: String, wanted: String, exact: Int, partial: Int): Int = when {
        value.isEmpty() -> 0
        value == wanted -> exact
        value.startsWith(wanted) || value.contains(" $wanted") || value.contains(wanted) -> partial
        wanted.contains(value) && value.length >= 3 -> partial / 2
        else -> tokenScore(value, wanted).coerceAtMost(partial / 2)
    }

    /** Todas las palabras del pedido aparecen en el campo (en cualquier orden). */
    private fun tokenScore(haystack: String, wanted: String): Int {
        val tokens = wanted.split(' ').filter { it.length >= 2 }
        if (tokens.isEmpty()) return 0
        val words = haystack.split(' ').toSet()
        val hits = tokens.count { token -> words.any { it.startsWith(token) } }
        return if (hits == tokens.size) 20 else 0
    }
}
