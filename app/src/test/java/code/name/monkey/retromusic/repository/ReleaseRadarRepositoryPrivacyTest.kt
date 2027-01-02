package code.name.monkey.retromusic.repository

import android.database.Cursor
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.MbArtistSearchResponse
import code.name.monkey.retromusic.network.MbReleaseBrowseResponse
import code.name.monkey.retromusic.network.ReleaseRadarService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ReleaseRadarRepositoryPrivacyTest {

    @Test
    fun loadArtistsExcludesVaultPaths() {
        val context = RuntimeEnvironment.getApplication()
        val repository = ReleaseRadarRepository(
            context,
            FakeSongRepository(
                listOf(
                    song(context, "public.mp3", "Public Artist"),
                    song(context, "vault/private.mp3", "Private Artist")
                )
            ),
            UnusedReleaseRadarService
        ) { true }

        val artists = runBlocking { repository.loadArtists() }

        assertEquals(listOf("Public Artist"), artists)
    }

    @Test
    fun searchDoesNothingWhenOptInIsDisabled() {
        val context = RuntimeEnvironment.getApplication()
        val repository = ReleaseRadarRepository(
            context,
            FakeSongRepository(emptyList()),
            UnusedReleaseRadarService
        ) { false }

        val result = runBlocking { repository.search(listOf("Public Artist")) }

        assertEquals(0, result.consultedArtists)
        assertEquals(0, result.failedArtists)
        assertEquals(0, result.releases.size)
    }

    private fun song(context: android.content.Context, relativePath: String, artist: String) = Song(
        id = 1,
        title = "Title",
        trackNumber = 1,
        year = 2024,
        duration = 1000,
        data = File(context.filesDir, relativePath).absolutePath,
        dateModified = 1,
        albumId = 1,
        albumName = "Album",
        artistId = 1,
        artistName = artist,
        composer = "",
        albumArtist = ""
    )

    private class FakeSongRepository(private val items: List<Song>) : SongRepository {
        override fun songs(): List<Song> = items
        override fun songs(cursor: Cursor?): List<Song> = throw UnsupportedOperationException()
        override fun sortedSongs(cursor: Cursor?): List<Song> = throw UnsupportedOperationException()
        override fun songs(query: String): List<Song> = throw UnsupportedOperationException()
        override fun songsByFilePath(filePath: String, ignoreBlacklist: Boolean): List<Song> =
            throw UnsupportedOperationException()
        override fun song(cursor: Cursor?): Song = throw UnsupportedOperationException()
        override fun song(songId: Long): Song = throw UnsupportedOperationException()
    }

    private object UnusedReleaseRadarService : ReleaseRadarService {
        override suspend fun searchArtist(
            query: String,
            fmt: String,
            limit: Int,
            userAgent: String
        ): MbArtistSearchResponse = throw UnsupportedOperationException()

        override suspend fun getArtistReleases(
            artist: String,
            inc: String,
            fmt: String,
            limit: Int,
            offset: Int,
            userAgent: String
        ): MbReleaseBrowseResponse = throw UnsupportedOperationException()
    }
}
