/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.vault

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VaultLibrarySessionTest {

    private val publicSong = song(1L)
    private val vaultSong = VaultSong(
        vaultItemId = 7L,
        id = VaultSong.syntheticIdFor(7L),
        title = "Privado",
        blobPath = "/data/user/0/app/files/vault/7.vault",
        duration = 1000L,
        dateModified = 1L,
        albumName = "Álbum privado",
        artistName = "Artista privado"
    )

    @Test
    fun bloqueadoNoModificaLaBibliotecaPublica() {
        val session = VaultLibrarySession()
        val publicSongs = listOf(publicSong)

        assertFalse(session.isUnlocked())
        assertSame(publicSongs, session.merge(publicSongs))
    }

    @Test
    fun desbloqueadoAgregaVaultSongSinPerderSuTipo() {
        val session = VaultLibrarySession()
        session.unlock(listOf(vaultSong))

        val merged = session.merge(listOf(publicSong))

        assertTrue(session.isUnlocked())
        assertEquals(2, merged.size)
        assertSame(publicSong, merged.first())
        assertSame(vaultSong, merged.last())
        assertTrue(merged.last().isVaultContent())
    }

    @Test
    fun bloquearEliminaLasCancionesDelBaul() {
        val session = VaultLibrarySession()
        session.unlock(listOf(vaultSong))
        session.lock()

        assertFalse(session.isUnlocked())
        assertTrue(session.currentSongs().isEmpty())
        assertEquals(listOf(publicSong), session.merge(listOf(publicSong)))
    }

    @Test
    fun noDuplicaUnIdSinteticoSiYaExisteEnLaListaPublica() {
        val session = VaultLibrarySession()
        session.unlock(listOf(vaultSong))
        val flattened = Song(
            id = vaultSong.id,
            title = vaultSong.title,
            trackNumber = 0,
            year = 0,
            duration = vaultSong.duration,
            data = vaultSong.blobPath,
            dateModified = 1L,
            albumId = 0L,
            albumName = vaultSong.albumName,
            artistId = 0L,
            artistName = vaultSong.artistName,
            composer = "",
            albumArtist = ""
        )

        assertEquals(1, session.merge(listOf(flattened)).size)
    }

    private fun song(id: Long) = Song(
        id = id,
        title = "Pública $id",
        trackNumber = 0,
        year = 2024,
        duration = 1000L,
        data = "/music/$id.mp3",
        dateModified = 1L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = "",
        albumArtist = ""
    )
}
