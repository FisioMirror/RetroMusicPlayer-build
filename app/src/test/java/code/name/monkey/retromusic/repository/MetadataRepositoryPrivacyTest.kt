package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class MetadataRepositoryPrivacyTest {

    @Test
    fun metadatosSinContextoFallaCerrado() {
        assertTrue(isVaultMetadataSong(null, song("/public/song.mp3")))
    }

    @Test
    fun metadatosBloqueanRutaDelBaulAunquePierdaElTipo() {
        val context = RuntimeEnvironment.getApplication()
        val path = File(context.filesDir, "vault/private.mp3").absolutePath

        assertTrue(isVaultMetadataSong(context, song(path)))
    }

    @Test
    fun metadatosPermitenRutaPublica() {
        val context = RuntimeEnvironment.getApplication()

        assertFalse(isVaultMetadataSong(context, song(File(context.filesDir, "public.mp3").absolutePath)))
    }

    private fun song(path: String) = Song(
        id = 1,
        title = "Title",
        trackNumber = 1,
        year = 2024,
        duration = 1000,
        data = path,
        dateModified = 1,
        albumId = 1,
        albumName = "Album",
        artistId = 1,
        artistName = "Artist",
        composer = "",
        albumArtist = ""
    )
}
