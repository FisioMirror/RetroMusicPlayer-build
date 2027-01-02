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

import code.name.monkey.retromusic.service.voice.VoiceSearchQuery.Focus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSearchQueryTest {

    @Test
    fun genericRequestHasNoFilters() {
        assertTrue(VoiceSearchQuery.parse(null).isGeneric)
        assertTrue(VoiceSearchQuery.parse("pon").isGeneric)
    }

    @Test
    fun titleAndArtistAreSplit() {
        val q = VoiceSearchQuery.parse("Pon Despacito de Luis Fonsi")
        assertEquals(Focus.SONG, q.focus)
        assertEquals("despacito", q.title)
        assertEquals("luis fonsi", q.artist)
    }

    @Test
    fun englishByIsSupported() {
        val q = VoiceSearchQuery.parse("play Bohemian Rhapsody by Queen on Retro Music")
        assertEquals("bohemian rhapsody", q.title)
        assertEquals("queen", q.artist)
    }

    @Test
    fun artistPrefixSetsArtistFocus() {
        val q = VoiceSearchQuery.parse("poné música de Shakira")
        assertEquals(Focus.ARTIST, q.focus)
        assertEquals("shakira", q.artist)
    }

    @Test
    fun albumWithArtist() {
        val q = VoiceSearchQuery.parse("reproduce el álbum Thriller de Michael Jackson")
        assertEquals(Focus.ALBUM, q.focus)
        assertEquals("thriller", q.album)
        assertEquals("michael jackson", q.artist)
    }

    @Test
    fun playlistAndShuffle() {
        val q = VoiceSearchQuery.parse("pon la playlist para correr en aleatorio")
        assertEquals(Focus.PLAYLIST, q.focus)
        assertEquals("para correr", q.playlist)
        assertTrue(q.shuffle)
    }

    @Test
    fun structuredExtrasWin() {
        val q = VoiceSearchQuery.parse(
            "algo cualquiera",
            focus = Focus.ARTIST,
            extraArtist = "Soda Stereo",
        )
        assertEquals("soda stereo", q.artist)
        assertFalse(q.shuffle)
    }

    @Test
    fun normalizeRemovesAccentsAndPunctuation() {
        assertEquals("cancion de amor", VoiceSearchQuery.normalize("¡Canción  de Amor!"))
    }

    private data class Track(val title: String, val artist: String, val album: String)

    private val ranker = VoiceSearchRanker<Track>({ it.title }, { it.artist }, { it.album })
    private val library = listOf(
        Track("Despacito", "Luis Fonsi", "Vida"),
        Track("Despacito (Remix)", "Luis Fonsi", "Vida"),
        Track("Corazón de Melón", "Rosemary Clooney", "Hits"),
        Track("Échame la Culpa", "Luis Fonsi", "Vida"),
        Track("Despacito", "Cover Band", "Covers"),
    )

    @Test
    fun exactTitleAndArtistRankFirst() {
        val ranked = ranker.rank(VoiceSearchQuery.parse("pon despacito de luis fonsi"), library)
        assertEquals(Track("Despacito", "Luis Fonsi", "Vida"), ranked.first())
        assertFalse(ranked.any { it.artist == "Cover Band" })
    }

    @Test
    fun titleContainingSeparatorFallsBackToFreeText() {
        val strict = ranker.rank(VoiceSearchQuery.parse("pon corazón de melón"), library)
        assertTrue(strict.isEmpty())
        val loose = ranker.rank(
            VoiceSearchQuery.parse("pon corazón de melón").copy(title = null, artist = null),
            library
        )
        assertEquals("Corazón de Melón", loose.first().title)
    }

    @Test
    fun accentInsensitiveMatch() {
        val ranked = ranker.rank(VoiceSearchQuery.parse("echame la culpa"), library)
        assertEquals("Échame la Culpa", ranked.first().title)
    }
}
