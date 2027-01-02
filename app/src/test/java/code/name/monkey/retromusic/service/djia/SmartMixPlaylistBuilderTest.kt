package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SmartMixPlaylistBuilderTest {

    private fun makeSong(id: Long, title: String = "Song $id"): Song = Song(
        id = id,
        title = title,
        artistName = "Artist $id",
        albumName = "Album $id",
        duration = 180_000L,
        data = "/music/song$id.mp3",
        trackNumber = id.toInt(),
        year = 2020,
        albumId = id,
        artistId = id,
        dateModified = System.currentTimeMillis(),
        composer = null,
        albumArtist = null
    )

    private fun makeMixResult(songs: List<Song>, totalMinutes: Int = 45): DjIaEngine.MixResult =
        DjIaEngine.MixResult(
            songs = songs,
            title = "Test Mix",
            totalMinutes = totalMinutes,
            skippedByRule = 0,
            blocks = emptyList()
        )

    @Test
    fun `defaultPlaylistName generates readable name`() {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        calendar.set(2026, Calendar.DECEMBER, 28, 12, 0, 0)
        val nowMs = calendar.timeInMillis
        val mix = makeMixResult(listOf(makeSong(1), makeSong(2)), totalMinutes = 30)
        val name = SmartMixPlaylistBuilder.defaultPlaylistName(mix, nowMs)
        assertTrue(name.contains("DJ Mix"))
        assertTrue(name.contains("28"))
        assertTrue(name.contains("dic"))
        assertTrue(name.contains("2026"))
        assertTrue(name.contains("30 min"))
        assertTrue(name.contains("2 temas"))
    }

    @Test
    fun `buildPlaylistEntity uses custom name`() {
        val mix = makeMixResult(listOf(makeSong(1)))
        val entity = SmartMixPlaylistBuilder.buildPlaylistEntity("Mi Playlist", mix)
        assertEquals("Mi Playlist", entity.playlistName)
        assertEquals(0L, entity.playListId)
    }

    @Test
    fun `buildPlaylistEntity generates name when blank`() {
        val mix = makeMixResult(listOf(makeSong(1)))
        val entity = SmartMixPlaylistBuilder.buildPlaylistEntity("", mix)
        assertTrue(entity.playlistName.contains("DJ Mix"))
    }

    @Test
    fun `buildPlaylistEntity trims whitespace name`() {
        val mix = makeMixResult(listOf(makeSong(1)))
        val entity = SmartMixPlaylistBuilder.buildPlaylistEntity("  Mi Playlist  ", mix)
        assertEquals("Mi Playlist", entity.playlistName)
    }

    @Test
    fun `buildSongEntities filters invalid songs`() {
        val valid = makeSong(1)
        val invalid = makeSong(0) // id = 0
        val empty = Song.emptySong
        val songs = listOf(valid, invalid, empty)
        val entities = SmartMixPlaylistBuilder.buildSongEntities(songs, playlistId = 100L)
        assertEquals(1, entities.size)
        assertEquals(1L, entities[0].id)
        assertEquals(100L, entities[0].playlistCreatorId)
    }

    @Test
    fun `buildSongEntities preserves order`() {
        val songs = listOf(makeSong(3), makeSong(1), makeSong(2))
        val entities = SmartMixPlaylistBuilder.buildSongEntities(songs, playlistId = 100L)
        assertEquals(3, entities.size)
        assertEquals(3L, entities[0].id)
        assertEquals(1L, entities[1].id)
        assertEquals(2L, entities[2].id)
    }

    @Test
    fun `buildSongEntities removes duplicate song ids while preserving first occurrence`() {
        val songs = listOf(
            makeSong(1),
            makeSong(2),
            makeSong(1, title = "Duplicate")
        )

        val entities = SmartMixPlaylistBuilder.buildSongEntities(songs, playlistId = 100L)

        assertEquals(listOf(1L, 2L), entities.map { it.id })
    }

    @Test
    fun `validateMixForPlaylist returns null for valid mix`() {
        val mix = makeMixResult(listOf(makeSong(1), makeSong(2)))
        assertNull(SmartMixPlaylistBuilder.validateMixForPlaylist(mix))
    }

    @Test
    fun `validateMixForPlaylist returns error for null`() {
        assertEquals("No hay mezcla para guardar", SmartMixPlaylistBuilder.validateMixForPlaylist(null))
    }

    @Test
    fun `validateMixForPlaylist returns error for empty songs`() {
        val mix = makeMixResult(emptyList())
        assertEquals("La mezcla está vacía", SmartMixPlaylistBuilder.validateMixForPlaylist(mix))
    }

    @Test
    fun `validateMixForPlaylist returns error for all invalid songs`() {
        val mix = makeMixResult(listOf(makeSong(0), Song.emptySong))
        assertEquals("No hay canciones válidas", SmartMixPlaylistBuilder.validateMixForPlaylist(mix))
    }
}
