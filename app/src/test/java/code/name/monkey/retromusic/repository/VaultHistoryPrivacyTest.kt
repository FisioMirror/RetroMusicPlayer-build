/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package code.name.monkey.retromusic.repository

import android.app.Application
import android.content.Context
import androidx.room.Room
import code.name.monkey.retromusic.db.HistoryEntity
import code.name.monkey.retromusic.db.PlayCountEntity
import code.name.monkey.retromusic.db.RetroDatabase
import code.name.monkey.retromusic.db.toPlayCount
import code.name.monkey.retromusic.service.vault.VaultSong
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** N12/F4 — las pistas del baúl no entran al historial ni a los contadores de reproducción. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VaultHistoryPrivacyTest {

    private lateinit var context: Context
    private lateinit var database: RetroDatabase
    private lateinit var repository: RealRoomRepository

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, RetroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RealRoomRepository(
            database.playlistDao(),
            database.playCountDao(),
            database.historyDao(),
            database.djAudioFeaturesDao(),
            context
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun vaultSong(vaultItemId: Long = 7L) = VaultSong(
        vaultItemId = vaultItemId,
        id = VaultSong.syntheticIdFor(vaultItemId),
        title = "Secreto",
        blobPath = "/data/vault/$vaultItemId.vault",
        duration = 2_000L,
        dateModified = 0L,
        albumName = "Privado",
        artistName = "Artista"
    )

    private fun publicSong(id: Long = 42L, data: String = "/music/$id.mp3") = code.name.monkey.retromusic.model.Song(
        id = id,
        title = "Pública",
        trackNumber = 1,
        year = 2026,
        duration = 2_000L,
        data = data,
        dateModified = 0L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = null,
        albumArtist = null
    )

    private fun historyRow(id: Long, title: String) = HistoryEntity(
        id = id,
        title = title,
        trackNumber = 1,
        year = 2026,
        duration = 2_000L,
        data = "/data/$id",
        dateModified = 0L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = null,
        albumArtist = null,
        timePlayed = 100L
    )

    private fun playCountRow(id: Long, title: String) = PlayCountEntity(
        id = id,
        title = title,
        trackNumber = 1,
        year = 2026,
        duration = 2_000L,
        data = "/data/$id",
        dateModified = 0L,
        albumId = 1L,
        albumName = "Álbum",
        artistId = 1L,
        artistName = "Artista",
        composer = null,
        albumArtist = null,
        timePlayed = 100L,
        playCount = 1
    )

    @Test
    fun vaultTrackIsNeverWrittenToHistoryOrPlayCount() = runBlocking {
        val vault = vaultSong()
        repository.upsertSongInHistory(vault)
        repository.upsertSongInPlayCount(vault.toPlayCount())

        assertTrue(database.historyDao().historySongs().isEmpty())
        assertTrue(database.playCountDao().playCountSongs().isEmpty())
    }

    @Test
    fun pathBasedVaultTrackIsNeverWrittenToHistoryOrPlayCount() = runBlocking {
        val path = File(context.filesDir, "vault/private.mp3").absolutePath
        val vaultPathSong = publicSong(data = path)

        repository.upsertSongInHistory(vaultPathSong)
        repository.upsertSongInPlayCount(vaultPathSong.toPlayCount())

        assertTrue(database.historyDao().historySongs().isEmpty())
        assertTrue(database.playCountDao().playCountSongs().isEmpty())
    }

    @Test
    fun publicTrackStillReachesHistoryAndPlayCount() = runBlocking {
        val public = publicSong()
        repository.upsertSongInHistory(public)
        repository.upsertSongInPlayCount(public.toPlayCount())

        assertEquals(listOf(42L), repository.historySongs().map { it.id })
        assertEquals(listOf(42L), repository.playCountSongs().map { it.id })
        assertNotNull(repository.findSongExistInPlayCount(42L))
    }

    @Test
    fun legacyVaultRowsAreHiddenFromReadQueries() = runBlocking {
        val vaultId = VaultSong.syntheticIdFor(3L)
        database.historyDao().upsertSongInHistory(historyRow(vaultId, "Secreto"))
        database.historyDao().upsertSongInHistory(historyRow(42L, "Pública"))
        database.playCountDao().upsertSongInPlayCount(playCountRow(vaultId, "Secreto"))
        database.playCountDao().upsertSongInPlayCount(playCountRow(42L, "Pública"))

        assertEquals(listOf(42L), repository.historySongs().map { it.id })
        assertEquals(listOf(42L), repository.playCountSongs().map { it.id })
        assertNull(repository.findSongExistInPlayCount(vaultId))
        assertNotNull(repository.findSongExistInPlayCount(42L))
    }
}
