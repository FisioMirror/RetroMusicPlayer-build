package code.name.monkey.retromusic.network.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyImportProtocolTest {

    private fun remote(title: String, artist: String, id: String = title.hashCode().toString()) =
        SpotifyRemoteTrack(id = id, uri = "spotify:track:$id", title = title, artist = artist)

    private fun local(index: Int, title: String, artist: String) =
        SpotifyLibraryCandidate(index = index, title = title, artist = artist)

    @Test fun `coincidencia exacta remoto a local`() {
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = listOf(remote("Bohemian Rhapsody", "Queen")),
            library = listOf(local(0, "Bohemian Rhapsody", "Queen"), local(1, "Other", "Artist"))
        )
        assertEquals(1, mapping.matches.size)
        assertEquals(0, mapping.matches.first().localIndex)
        assertTrue(mapping.unmatchedRemote.isEmpty())
    }

    @Test fun `normaliza tildes y mayusculas`() {
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = listOf(remote("Canción de Verano", "LOS AUTÉNTICOS DECIBELS")),
            library = listOf(local(3, "cancion de verano", "los autenticos decibel"))
        )
        assertEquals(1, mapping.matches.size)
        assertEquals(3, mapping.matches.first().localIndex)
    }

    @Test fun `sin coincidencia debajo del umbral`() {
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = listOf(remote("Completely Different Song", "Nobody")),
            library = listOf(local(0, "Bohemian Rhapsody", "Queen"))
        )
        assertTrue(mapping.matches.isEmpty())
        assertEquals(1, mapping.unmatchedRemote.size)
    }

    @Test fun `cada pista local se usa una sola vez`() {
        // Dos remotos idénticos compiten por la misma pista local: solo una coincide.
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = listOf(
                remote("Song", "Artist", id = "r1"),
                remote("Song", "Artist", id = "r2")
            ),
            library = listOf(local(0, "Song", "Artist"))
        )
        assertEquals(1, mapping.matches.size)
        assertEquals(1, mapping.unmatchedRemote.size)
        assertEquals(0, mapping.matches.first().localIndex)
    }

    @Test fun `elige el mejor score entre candidatos`() {
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = listOf(remote("Imagine", "John Lennon")),
            library = listOf(
                local(0, "Imagine Dragons Song", "Imagine Dragons"),
                local(1, "Imagine", "John Lennon")
            )
        )
        assertEquals(1, mapping.matches.size)
        assertEquals(1, mapping.matches.first().localIndex)
    }

    @Test fun `biblioteca vacia deja todos sin coincidencia`() {
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = listOf(remote("A", "B")),
            library = emptyList()
        )
        assertTrue(mapping.matches.isEmpty())
        assertEquals(1, mapping.unmatchedRemote.size)
    }

    @Test fun `remotos vacios no genera matches`() {
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = emptyList(),
            library = listOf(local(0, "A", "B"))
        )
        assertTrue(mapping.matches.isEmpty())
        assertTrue(mapping.unmatchedRemote.isEmpty())
    }

    @Test fun `matchedLocalIndices es distinto y ordenado por match`() {
        val mapping = SpotifyImportProtocol.matchRemoteToLibrary(
            remoteTracks = listOf(
                remote("First", "Artist One", id = "r1"),
                remote("Second", "Artist Two", id = "r2")
            ),
            library = listOf(
                local(5, "First", "Artist One"),
                local(2, "Second", "Artist Two")
            )
        )
        assertEquals(2, mapping.matches.size)
        assertEquals(listOf(5, 2), mapping.matchedLocalIndices)
    }
}
