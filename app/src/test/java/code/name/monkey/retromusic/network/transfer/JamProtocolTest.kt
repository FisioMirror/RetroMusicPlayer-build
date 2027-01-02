package code.name.monkey.retromusic.network.transfer

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class JamProtocolTest {
    @Test
    fun `sessions have unique ephemeral credentials`() {
        val first = JamProtocol.newSession()
        val second = JamProtocol.newSession()
        assertNotEquals(first.id, second.id)
        assertNotEquals(first.token, second.token)
        assertTrue(first.token.isNotBlank())
    }

    @Test
    fun `manifest round trip excludes local paths`() {
        val manifest = JamProtocol.Manifest(
            sessionId = "session",
            token = "token",
            tracks = listOf(
                JamProtocol.Track("song.mp3", "Song", "Artist", 12L, "a".repeat(64))
            )
        )
        val encoded = JamProtocol.encode(manifest)
        assertFalse(encoded.contains("/music/"))
        assertEquals(manifest, JamProtocol.decode(encoded))
    }

    @Test
    fun `frames preserve payload boundaries`() {
        val output = ByteArrayOutputStream()
        JamProtocol.writeFrame(output, "one".toByteArray())
        JamProtocol.writeFrame(output, "two".toByteArray())
        val input = ByteArrayInputStream(output.toByteArray())
        assertEquals("one", JamProtocol.readFrame(input).toString(Charsets.UTF_8))
        assertEquals("two", JamProtocol.readFrame(input).toString(Charsets.UTF_8))
    }

    @Test
    fun `matching songs ignores case and accents`() {
        val local = listOf(song(1L, "Canción", "Artista"))
        val incoming = listOf(
            JamProtocol.Track("song.mp3", "cancion", "artista", 1L, "a".repeat(64))
        )
        assertEquals(listOf(1L), JamProtocol.matchingSongs(local, incoming).map { it.id })
    }

    @Test
    fun `invalid session and track metadata are rejected`() {
        val missingToken = "{\"version\":1,\"sessionId\":\"session\",\"token\":\"\",\"tracks\":[]}"
        assertTrue(runCatching { JamProtocol.decode(missingToken) }.isFailure)

        val invalidHash = JamProtocol.Manifest(
            sessionId = "session",
            token = "token",
            tracks = listOf(JamProtocol.Track("song.mp3", "Song", "Artist", 12L, "bad"))
        )
        assertTrue(runCatching { JamProtocol.encode(invalidHash) }.isFailure)

        val invalidSize = invalidHash.copy(
            tracks = listOf(invalidHash.tracks.first().copy(sizeBytes = -1L, sha256 = "a".repeat(64)))
        )
        assertTrue(runCatching { JamProtocol.encode(invalidSize) }.isFailure)
    }

    @Test
    fun `unsafe file names are reduced to a safe basename`() {
        val manifest = JamProtocol.Manifest(
            sessionId = "session",
            token = "token",
            tracks = listOf(
                JamProtocol.Track("../song.mp3", "Song", "Artist", 12L, "a".repeat(64))
            )
        )

        val encoded = JamProtocol.encode(manifest)
        assertFalse(encoded.contains(".."))
        assertEquals("song.mp3", JamProtocol.decode(encoded).tracks.first().name)
    }

    private fun song(id: Long, title: String, artist: String) = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = 2024,
        duration = 1000L,
        data = "/music/$title.mp3",
        dateModified = 0L,
        albumId = 1L,
        albumName = "Album",
        artistId = 1L,
        artistName = artist,
        composer = "",
        albumArtist = ""
    )
}
