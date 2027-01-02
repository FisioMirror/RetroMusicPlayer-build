package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class LyricsRemoteSearchPrivacyTest {

    @Test
    fun bloqueaBaulYPathsNoVerificables() {
        val context = RuntimeEnvironment.getApplication()
        val search = LyricsRemoteSearch(
            remoteEnabled = true,
            networkEnabled = true,
            neteaseEnabled = false,
            context = context
        )

        assertTrue(search.isBlocked(song(File(context.filesDir, "vault/private.mp3").absolutePath)))
        assertTrue(search.isBlocked(song("")))
        assertFalse(search.isBlocked(song(File(context.filesDir, "public.mp3").absolutePath)))
    }

    @Test
    fun sinContextoFallaCerrado() {
        val search = LyricsRemoteSearch(
            remoteEnabled = true,
            networkEnabled = true,
            neteaseEnabled = false
        )

        assertTrue(search.isBlocked(song("/public.mp3")))
    }

    private fun song(path: String) = Song(
        id = 1L,
        title = "Title",
        trackNumber = 1,
        year = 2024,
        duration = 1000L,
        data = path,
        dateModified = 0L,
        albumId = 1L,
        albumName = "Album",
        artistId = 1L,
        artistName = "Artist",
        composer = null,
        albumArtist = null
    )
}
