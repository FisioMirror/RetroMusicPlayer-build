package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DjContextualLibraryPlannerTest {
    @Test
    fun `plays only the requested number of artist songs`() {
        val songs = listOf(song(1, "Uno", "Marcos Witt"), song(2, "Dos", "Marcos Witt"), song(3, "Otro", "OTro Artista"))
        val result = DjContextualLibraryPlanner.select(
            DjContextualCommand.PlayArtists(listOf("marcos witt"), 2),
            songs,
            emptyMap()
        )
        assertEquals(listOf(1L, 2L), result.songs.map { it.id })
        assertTrue(result.unmatchedArtists.isEmpty())
    }

    @Test
    fun `combines several artists without duplicating songs`() {
        val songs = listOf(
            song(1, "A1", "Artist One"),
            song(2, "A2", "Artist One"),
            song(3, "B1", "Artist Two")
        )
        val result = DjContextualLibraryPlanner.select(
            DjContextualCommand.CreatePlaylist("mezcla", listOf("Artist One", "Artist Two", "Missing"), emptyList(), emptyList(), 3),
            songs,
            emptyMap()
        )
        assertEquals(listOf(1L, 3L, 2L), result.songs.map { it.id })
        assertEquals(listOf("Missing"), result.unmatchedArtists)
    }

    @Test
    fun `mixes requested genres and moods using local features`() {
        val songs = listOf(
            song(1, "Balada", "A"),
            song(2, "Merengue", "B"),
            song(3, "Zongo", "C"),
            song(4, "Rock", "D")
        )
        val features = mapOf(
            1L to DjContextualLibraryPlanner.Features(genre = "Balada romántica"),
            2L to DjContextualLibraryPlanner.Features(genre = "Merengue"),
            3L to DjContextualLibraryPlanner.Features(genre = "Zongo"),
            4L to DjContextualLibraryPlanner.Features(genre = "Rock", mood = "energetic")
        )
        val result = DjContextualLibraryPlanner.select(
            DjContextualCommand.CreatePlaylist("mezcla", emptyList(), listOf("balada", "merengue", "zongo"), emptyList(), 3),
            songs,
            features
        )
        assertEquals(listOf(1L, 2L, 3L), result.songs.map { it.id })
    }

    private fun song(id: Long, title: String, artist: String) = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = 2020,
        duration = 180_000L,
        data = "/music/$id.mp3",
        dateModified = 0L,
        albumId = 1L,
        albumName = "Album",
        artistId = id,
        artistName = artist,
        composer = null,
        albumArtist = null
    )
}
