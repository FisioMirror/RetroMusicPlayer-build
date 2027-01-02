package code.name.monkey.retromusic.db

import android.app.Application
import android.content.Context
import androidx.room.Room
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine
import code.name.monkey.retromusic.service.djia.SmartMixPlaylistBuilder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DjPlaylistPersistenceTest {

    private lateinit var context: Context
    private lateinit var database: RetroDatabase

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, RetroDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `reusing song entities does not overwrite another playlist`() {
        val songs = listOf(1L, 2L).map { id ->
            Song(
                id = id,
                title = "Song $id",
                trackNumber = id.toInt(),
                year = 2026,
                duration = 180_000L,
                data = "/music/song$id.mp3",
                dateModified = 1L,
                albumId = id,
                albumName = "Album $id",
                artistId = id,
                artistName = "Artist $id",
                composer = null,
                albumArtist = null
            )
        }
        runBlocking {
            withContext(Dispatchers.IO) {
                val dao = database.playlistDao()
                val firstId = dao.createPlaylistWithSongs(
                    code.name.monkey.retromusic.db.PlaylistEntity(playlistName = "First"),
                    SmartMixPlaylistBuilder.buildSongEntities(songs, 0L)
                )
                val reused = dao.favoritesSongs(firstId)
                val secondId = dao.createPlaylistWithSongs(
                    code.name.monkey.retromusic.db.PlaylistEntity(playlistName = "Second"),
                    reused
                )

                assertEquals(2, dao.favoritesSongs(firstId).size)
                assertEquals(2, dao.favoritesSongs(secondId).size)
                assertEquals(firstId, dao.favoritesSongs(firstId).first().playlistCreatorId)
                assertEquals(secondId, dao.favoritesSongs(secondId).first().playlistCreatorId)
            }
        }
    }

    @Test
    fun `DJ mix playlist and songs are persisted together`() {
        val songs = listOf(1L, 2L).map { id ->
            Song(
                id = id,
                title = "Song $id",
                trackNumber = id.toInt(),
                year = 2026,
                duration = 180_000L,
                data = "/music/song$id.mp3",
                dateModified = 1L,
                albumId = id,
                albumName = "Album $id",
                artistId = id,
                artistName = "Artist $id",
                composer = null,
                albumArtist = null
            )
        }
        val mix = DjIaEngine.MixResult(
            songs = songs,
            title = "Test",
            totalMinutes = 6,
            skippedByRule = 0,
            blocks = emptyList()
        )
        runBlocking {
            withContext(Dispatchers.IO) {
                val dao = database.playlistDao()
                val entities = SmartMixPlaylistBuilder.buildSongEntities(songs, 0L)
                val playlistId = dao.createPlaylistWithSongs(
                    SmartMixPlaylistBuilder.buildPlaylistEntity("DJ test", mix),
                    entities
                )

                assertEquals(2, entities.size)
                assertEquals(2, dao.favoritesSongs(playlistId).size)
                assertEquals(playlistId, dao.favoritesSongs(playlistId).first().playlistCreatorId)
                assertEquals("DJ test", dao.playlist("DJ test").single().playlistName)
            }
        }
    }
}
