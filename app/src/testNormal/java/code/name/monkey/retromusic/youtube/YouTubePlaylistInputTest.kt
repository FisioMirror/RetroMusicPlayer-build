package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubePlaylistInputTest {

    private val videoId = "dQw4w9WgXcQ"
    private val playlistId = "PLtest_123-abc"

    @Test
    fun parsePlaylistUrlDevuelvePlaylist() {
        assertEquals(
            YouTubeInput.Playlist(playlistId),
            YouTubeInputParser.parse("https://www.youtube.com/playlist?list=$playlistId")
        )
        assertEquals(
            YouTubeInput.Playlist(playlistId),
            YouTubeInputParser.parse("https://music.youtube.com/playlist?list=$playlistId")
        )
    }

    @Test
    fun watchConPlaylistSigueSiendoVideo() {
        assertEquals(
            YouTubeInput.Video(videoId),
            YouTubeInputParser.parse("https://www.youtube.com/watch?v=$videoId&list=$playlistId")
        )
    }

    @Test
    fun extractPlaylistIdRechazaOtrosDominios() {
        assertNull(YouTubeInputParser.extractPlaylistId("https://vimeo.com/playlist?list=$playlistId"))
        assertNull(YouTubeInputParser.extractPlaylistId("https://youtube.com.evil.example/playlist?list=$playlistId"))
    }

    @Test
    fun playlistUrlEsCanonica() {
        assertEquals(
            "https://www.youtube.com/playlist?list=$playlistId",
            YouTubeInputParser.playlistUrl(playlistId)
        )
    }

    @Test
    fun batchAceptaUrlsIdsComentariosYDeduplica() {
        val result = YouTubeBatchParser.parse(
            "# manifiesto\nhttps://youtu.be/$videoId\n${videoId}\nhttps://www.youtube.com/watch?v=$videoId\n"
        )
        assertEquals(1, result.items.size)
        assertEquals(videoId, result.items.single().videoId)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun batchRechazaLineasInvalidasYPlaylistSola() {
        val result = YouTubeBatchParser.parse(
            "https://vimeo.com/123\nhttps://www.youtube.com/playlist?list=$playlistId"
        )
        assertTrue(result.items.isEmpty())
        assertEquals(2, result.errors.size)
    }

    @Test
    fun batchAceptaArtistaTituloYNumerosParaResolver() {
        val result = YouTubeBatchParser.parse(
            "Queen - Bohemian Rhapsody\n1. Daft Punk - One More Time"
        )

        assertTrue(result.errors.isEmpty())
        assertEquals(2, result.items.size)
        assertEquals("Queen Bohemian Rhapsody", result.items[0].query)
        assertEquals("Daft Punk One More Time", result.items[1].query)
        assertNull(result.items[0].videoId)
    }

    @Test
    fun batchNoConvierteUrlsExternasEnBusquedas() {
        val result = YouTubeBatchParser.parse("https://vimeo.com/123")

        assertTrue(result.items.isEmpty())
        assertEquals(1, result.errors.size)
    }
}
