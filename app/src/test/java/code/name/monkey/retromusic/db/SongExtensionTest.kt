/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.db

import code.name.monkey.retromusic.service.vault.VaultSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SongExtensionTest {

    @Test
    fun songEntityDelBaulSeReconstruyeComoVaultSong() {
        val id = VaultSong.syntheticIdFor(7L)
        val entity = songEntity(id, "/data/user/0/app/files/vault/7.vault")

        val song = entity.toSong()

        assertTrue(song is VaultSong)
        assertEquals(7L, (song as VaultSong).vaultItemId)
        assertEquals(entity.data, song.blobPath)
    }

    @Test
    fun songEntityPublicoNoCambiaDeTipo() {
        val song = songEntity(42L, "/music/public.mp3").toSong()

        assertFalse(song is VaultSong)
        assertEquals(42L, song.id)
    }

    private fun songEntity(id: Long, path: String) = SongEntity(
        playlistCreatorId = 1L,
        id = id,
        title = "Canción",
        trackNumber = 0,
        year = 2024,
        duration = 1000L,
        data = path,
        dateModified = 1L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = "",
        albumArtist = ""
    )
}
