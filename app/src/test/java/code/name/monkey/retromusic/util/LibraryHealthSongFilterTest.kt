package code.name.monkey.retromusic.util

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.VaultSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class LibraryHealthSongFilterTest {

    @Test
    fun excluyeBaulPorIdYPathAunqueElArchivoNoExista() {
        val context = RuntimeEnvironment.getApplication()
        val public = song(1L, File(context.filesDir, "public.mp3").absolutePath)
        val privateByPath = song(
            2L,
            File(context.filesDir, "vault/private.mp3").absolutePath
        )
        val privateById = song(
            VaultSong.syntheticIdFor(7L),
            File(context.filesDir, "public-7.mp3").absolutePath
        )
        val unverifiable = song(3L, "")

        val result = filterPublicLibraryHealthSongs(
            listOf(public, privateByPath, privateById, unverifiable),
            context
        )

        assertEquals(listOf(public), result)
    }

    @Test
    fun policyDePathRechazaBaulYEntradasInvalidas() {
        val context = RuntimeEnvironment.getApplication()
        val publicPath = File(context.filesDir, "public.mp3").absolutePath
        val privatePath = File(context.filesDir, "vault/private.mp3").absolutePath

        assertTrue(isPublicSongPath(context, publicPath))
        assertFalse(isPublicSongPath(context, privatePath))
        assertFalse(isPublicSongPath(context, File(context.filesDir, "vault").absolutePath))
        assertFalse(isPublicSongPath(context, ""))
        assertFalse(isPublicSongPath(context, null))
    }

    private fun song(id: Long, path: String) = Song(
        id = id,
        title = "Canción $id",
        trackNumber = 1,
        year = 2024,
        duration = 180_000L,
        data = path,
        dateModified = 0L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = null,
        albumArtist = null
    )
}
