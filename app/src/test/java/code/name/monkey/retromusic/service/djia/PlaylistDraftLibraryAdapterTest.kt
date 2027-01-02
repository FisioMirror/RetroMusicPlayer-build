package code.name.monkey.retromusic.service.djia

import android.app.Application
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.VaultSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlaylistDraftLibraryAdapterTest {

    @Test
    fun mapsPublicSongsAndExcludesVaultSongs() {
        val publicSong = song(id = 7L, title = "Pública", duration = 183_000L)
        val vaultSong = VaultSong(
            vaultItemId = 9,
            id = VaultSong.syntheticIdFor(9),
            title = "Privada",
            blobPath = "/private/blob",
            duration = 100_000L,
            dateModified = 1L,
            albumName = "Privado",
            artistName = "Privado"
        )

        val candidates = PlaylistDraftLibraryAdapter.fromSongs(listOf(publicSong, vaultSong))

        assertEquals(1, candidates.size)
        assertEquals(7L, candidates.single().songId)
        assertEquals("Pública", candidates.single().title)
        assertEquals(183, candidates.single().durationSeconds)
    }

    @Test
    fun excludesSyntheticIdsEvenWhenParcelableTypeIsLost() {
        val songWithVaultId = song(
            id = VaultSong.syntheticIdFor(4),
            title = "Privada",
            duration = 1000L
        )

        assertTrue(PlaylistDraftLibraryAdapter.fromSongs(listOf(songWithVaultId)).isEmpty())
    }

    private fun song(id: Long, title: String, duration: Long) = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = 2024,
        duration = duration,
        data = "/public/$title.mp3",
        dateModified = 1L,
        albumId = 2L,
        albumName = "Álbum",
        artistId = 3L,
        artistName = "Artista",
        composer = "",
        albumArtist = ""
    )
}
