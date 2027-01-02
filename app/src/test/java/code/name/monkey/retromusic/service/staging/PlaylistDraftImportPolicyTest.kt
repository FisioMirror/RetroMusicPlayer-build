package code.name.monkey.retromusic.service.staging

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistDraftImportPolicyTest {

    @Test
    fun resuelveLasCancionesEnElOrdenSeleccionado() {
        val result = PlaylistDraftImportPolicy.resolveSongs(
            selected = listOf(track(1, 2L), track(2, 1L)),
            librarySongs = listOf(song(1L), song(2L)),
            isVault = { false }
        )

        assertEquals(listOf(2L, 1L), result?.map { it.id })
    }

    @Test
    fun rechazaLaImportacionSiFaltaUnaCancion() {
        val result = PlaylistDraftImportPolicy.resolveSongs(
            selected = listOf(track(1, 1L), track(2, 99L)),
            librarySongs = listOf(song(1L)),
            isVault = { false }
        )

        assertNull(result)
    }

    @Test
    fun rechazaLaImportacionSiAlgunaCancionEsPrivada() {
        val result = PlaylistDraftImportPolicy.resolveSongs(
            selected = listOf(track(1, 1L), track(2, 2L)),
            librarySongs = listOf(song(1L), song(2L)),
            isVault = { it.id == 2L }
        )

        assertNull(result)
    }

    @Test
    fun rechazaFilasPendientesOSinIdentificador() {
        assertNull(
            PlaylistDraftImportPolicy.resolveSongs(
                selected = listOf(track(1, 1L).copy(status = PlaylistDraftStatus.PENDING)),
                librarySongs = listOf(song(1L)),
                isVault = { false }
            )
        )
        assertNull(
            PlaylistDraftImportPolicy.resolveSongs(
                selected = listOf(track(1, null)),
                librarySongs = listOf(song(1L)),
                isVault = { false }
            )
        )
    }

    private fun track(position: Int, songId: Long?) = PlaylistDraftTrack(
        position = position,
        title = "Canción $position",
        status = PlaylistDraftStatus.MATCHED,
        matchedSongId = songId
    )

    private fun song(id: Long) = Song(
        id = id,
        title = "Canción $id",
        trackNumber = 1,
        year = 2024,
        duration = 180_000L,
        data = "/music/$id.mp3",
        dateModified = 0L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = null,
        albumArtist = null
    )
}
