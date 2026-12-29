/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeInputParserTest {

    companion object {
        private const val ID = "dQw4w9WgXcQ"
    }

    @Test
    fun parseUrlYoutubeWatchConHttpsExtraeVideoId() {
        assertEquals(
            YouTubeInput.Video(ID),
            YouTubeInputParser.parse("https://www.youtube.com/watch?v=$ID")
        )
    }

    @Test
    fun parseUrlYoutubeWatchSinHttpsExtraeVideoId() {
        assertEquals(
            YouTubeInput.Video(ID),
            YouTubeInputParser.parse("youtube.com/watch?v=$ID")
        )
    }

    @Test
    fun parseUrlYoutuBeConYSinHttpsExtraeVideoId() {
        assertEquals(YouTubeInput.Video(ID), YouTubeInputParser.parse("https://youtu.be/$ID"))
        assertEquals(YouTubeInput.Video(ID), YouTubeInputParser.parse("youtu.be/$ID"))
    }

    @Test
    fun parseUrlShortsExtraeVideoId() {
        assertEquals(YouTubeInput.Video(ID), YouTubeInputParser.parse("https://www.youtube.com/shorts/$ID"))
    }

    @Test
    fun parseUrlEmbedExtraeVideoId() {
        assertEquals(YouTubeInput.Video(ID), YouTubeInputParser.parse("https://www.youtube.com/embed/$ID"))
    }

    @Test
    fun parseUrlLiveExtraeVideoId() {
        assertEquals(YouTubeInput.Video(ID), YouTubeInputParser.parse("https://www.youtube.com/live/$ID"))
    }

    @Test
    fun parseUrlMusicYoutubeExtraeVideoId() {
        assertEquals(YouTubeInput.Video(ID), YouTubeInputParser.parse("https://music.youtube.com/watch?v=$ID"))
    }

    @Test
    fun parseUrlMYoutubeExtraeVideoId() {
        assertEquals(YouTubeInput.Video(ID), YouTubeInputParser.parse("https://m.youtube.com/watch?v=$ID"))
    }

    @Test
    fun parseUrlConParametroExtraExtraeVideoId() {
        assertEquals(
            YouTubeInput.Video(ID),
            YouTubeInputParser.parse("https://www.youtube.com/watch?v=$ID&t=30s")
        )
    }

    @Test
    fun parseUrlIdConGuionesYBajosExtraeVideoId() {
        assertEquals(
            YouTubeInput.Video("abc-DEF_12"),
            YouTubeInputParser.parse("https://youtu.be/abc-DEF_12")
        )
    }

    @Test
    fun watchUrlConstruyeUrlCanonica() {
        assertEquals("https://www.youtube.com/watch?v=$ID", YouTubeInputParser.watchUrl(ID))
    }

    @Test
    fun textoLibreSeClasificaComoQuery() {
        assertEquals(YouTubeInput.Query("canción de verano"), YouTubeInputParser.parse("canción de verano"))
        assertEquals(YouTubeInput.Query("hola"), YouTubeInputParser.parse("  hola  "))
    }

    @Test
    fun urlDeOtroDominioEsInvalidUrl() {
        assertEquals(
            YouTubeInput.InvalidUrl("https://vimeo.com/123"),
            YouTubeInputParser.parse("https://vimeo.com/123")
        )
    }

    @Test
    fun youtubeSinVideoEsInvalidUrl() {
        assertEquals(YouTubeInput.InvalidUrl("https://youtube.com"), YouTubeInputParser.parse("https://youtube.com"))
        assertEquals(
            YouTubeInput.InvalidUrl("https://www.youtube.com/"),
            YouTubeInputParser.parse("https://www.youtube.com/")
        )
    }

    @Test
    fun idMuyCortoEsInvalidUrl() {
        assertEquals(
            YouTubeInput.InvalidUrl("https://youtu.be/abc"),
            YouTubeInputParser.parse("https://youtu.be/abc")
        )
    }

    @Test
    fun textoVacioEsInvalidUrl() {
        assertEquals(YouTubeInput.InvalidUrl(""), YouTubeInputParser.parse(""))
        assertEquals(YouTubeInput.InvalidUrl(""), YouTubeInputParser.parse("   "))
    }

    @Test
    fun extractVideoIdValidoEnTodosLosFormatos() {
        assertEquals(ID, YouTubeInputParser.extractVideoId("https://www.youtube.com/watch?v=$ID"))
        assertEquals(ID, YouTubeInputParser.extractVideoId("youtube.com/watch?v=$ID"))
        assertEquals(ID, YouTubeInputParser.extractVideoId("https://youtu.be/$ID"))
        assertEquals(ID, YouTubeInputParser.extractVideoId("https://www.youtube.com/shorts/$ID"))
        assertEquals(ID, YouTubeInputParser.extractVideoId("https://www.youtube.com/embed/$ID"))
        assertEquals(ID, YouTubeInputParser.extractVideoId("https://www.youtube.com/live/$ID"))
        assertEquals(ID, YouTubeInputParser.extractVideoId("https://music.youtube.com/watch?v=$ID"))
        assertEquals(ID, YouTubeInputParser.extractVideoId("https://www.youtube.com/watch?v=$ID&t=30s"))
    }

    @Test
    fun extractVideoIdInvalidoDevuelveNull() {
        assertNull(YouTubeInputParser.extractVideoId("https://vimeo.com/123"))
        assertNull(YouTubeInputParser.extractVideoId("https://youtube.com"))
        assertNull(YouTubeInputParser.extractVideoId("https://youtu.be/abc"))
        assertNull(YouTubeInputParser.extractVideoId(""))
        assertNull(YouTubeInputParser.extractVideoId("canción de verano"))
    }

    @Test
    fun looksLikeUrlDetectaEsquemaYDominiosDeYoutube() {
        assertTrue(YouTubeInputParser.looksLikeUrl("https://example.com"))
        assertTrue(YouTubeInputParser.looksLikeUrl("youtube.com/watch?v=$ID"))
        assertTrue(YouTubeInputParser.looksLikeUrl("https://youtu.be/$ID"))
        assertFalse(YouTubeInputParser.looksLikeUrl("canción de verano"))
        assertFalse(YouTubeInputParser.looksLikeUrl(""))
    }

    @Test
    fun resultadoDeVideoEsInstanciaDeVideoConId() {
        val input = YouTubeInputParser.parse("https://youtu.be/$ID")
        assertTrue(input is YouTubeInput.Video)
        assertEquals(ID, (input as YouTubeInput.Video).videoId)
    }

    @Test
    fun extractVideoIdRechazaDominiosQueSoloContienenYoutube() {
        assertNull(YouTubeInputParser.extractVideoId("https://youtube.com.evil.example/watch?v=$ID"))
        assertNull(YouTubeInputParser.extractVideoId("https://evil.example/?next=youtube.com/watch?v=$ID"))
        assertNull(YouTubeInputParser.extractVideoId("https://youtu.be.evil.example/$ID"))
    }
}
