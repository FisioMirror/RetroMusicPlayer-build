/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.vault

import code.name.monkey.retromusic.model.Song

/**
 * Estado en memoria del desbloqueo del baúl para la biblioteca de la actividad.
 * No persiste el desbloqueo ni escribe canciones en MediaStore.
 */
class VaultLibrarySession {

    private var unlocked = false
    private var vaultSongs: List<VaultSong> = emptyList()

    @Synchronized
    fun isUnlocked(): Boolean = unlocked

    @Synchronized
    fun unlock(songs: List<VaultSong>) {
        vaultSongs = songs.toList()
        unlocked = true
    }

    @Synchronized
    fun lock() {
        unlocked = false
        vaultSongs = emptyList()
    }

    @Synchronized
    fun currentSongs(): List<VaultSong> = vaultSongs.toList()

    @Synchronized
    fun merge(publicSongs: List<Song>): List<Song> {
        if (!unlocked || vaultSongs.isEmpty()) return publicSongs
        val publicIds = publicSongs.mapTo(HashSet()) { it.id }
        return publicSongs + vaultSongs.filter { it.id !in publicIds }
    }
}
