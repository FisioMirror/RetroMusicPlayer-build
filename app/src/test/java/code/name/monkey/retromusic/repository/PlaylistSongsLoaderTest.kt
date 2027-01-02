package code.name.monkey.retromusic.repository

import android.database.MatrixCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistSongsLoaderTest {

    @Test
    fun mapaLaProjectionCompartidaYUsaFallbackDeCompositor() {
        val cursor = MatrixCursor(PlaylistSongsLoader.playlistSongProjection())
        cursor.addRow(
            arrayOf(
                11L,
                "Título",
                3,
                2024,
                180_000L,
                "/music/titulo.mp3",
                1_700_000_000L,
                22L,
                "Álbum",
                33L,
                "Artista",
                44L,
                null,
                null
            )
        )

        cursor.use {
            assertTrue(it.moveToFirst())
            val song = PlaylistSongsLoader.getPlaylistSongFromCursor(
                it,
                playlistId = 55L,
                composerFallback = "Fallback"
            )

            assertEquals(11L, song.id)
            assertEquals("Título", song.title)
            assertEquals(3, song.trackNumber)
            assertEquals(2024, song.year)
            assertEquals(180_000L, song.duration)
            assertEquals("/music/titulo.mp3", song.data)
            assertEquals(55L, song.playlistId)
            assertEquals(44L, song.idInPlayList)
            assertEquals("Fallback", song.composer)
            assertNull(song.albumArtist)
        }
    }

    @Test
    fun conservaCompositorYAlbumArtistCuandoExisten() {
        val cursor = MatrixCursor(PlaylistSongsLoader.playlistSongProjection())
        cursor.addRow(
            arrayOf(
                11L,
                "Título",
                3,
                2024,
                180_000L,
                "/music/titulo.mp3",
                1_700_000_000L,
                22L,
                "Álbum",
                33L,
                "Artista",
                44L,
                "Compositor",
                "Album artist"
            )
        )

        cursor.use {
            assertTrue(it.moveToFirst())
            val song = PlaylistSongsLoader.getPlaylistSongFromCursor(it, playlistId = 55L)

            assertEquals("Compositor", song.composer)
            assertEquals("Album artist", song.albumArtist)
        }
    }
}
