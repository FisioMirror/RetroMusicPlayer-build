package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateQualityTest {
    @Test
    fun bestBitrateIndexIgnoraDesconocidosYEligeMayor() {
        assertEquals(2, DuplicateQualityPolicy.bestBitrateIndex(listOf(-1, 128, 320, 192)))
        assertEquals(0, DuplicateQualityPolicy.bestBitrateIndex(listOf(320, 320, 128)))
    }

    @Test
    fun bestBitrateIndexDevuelveNullSiNoHayDatos() {
        assertNull(DuplicateQualityPolicy.bestBitrateIndex(emptyList()))
        assertNull(DuplicateQualityPolicy.bestBitrateIndex(listOf(-1, 0)))
    }

    @Test
    fun withRepresentativeCambiaReferenciaSinModificarGrupoOriginal() {
        val first = info(1, 128)
        val second = info(2, 320)
        val group = DuplicateGroup(
            id = "group-1",
            representative = first,
            members = listOf(second),
            score = 0.9f,
            threshold = 0.3f
        )

        val updated = group.withRepresentative(2L)!!
        assertEquals(2L, updated.representative.song.id)
        assertEquals(listOf(1L), updated.members.map { it.song.id })
        assertEquals(1L, group.representative.song.id)
        assertTrue(group.withRepresentative(99L) == null)
    }

    private fun info(id: Long, bitrate: Int) = DuplicateSongInfo(
        song = Song(
            id = id,
            title = "Song $id",
            trackNumber = 1,
            year = 2024,
            duration = 200_000,
            data = "/tmp/$id.mp3",
            dateModified = 0,
            albumId = id,
            albumName = "Album",
            artistId = id,
            artistName = "Artist",
            composer = null,
            albumArtist = null
        ),
        fingerprintBase64 = "",
        durationSeconds = 200,
        bitrateKbps = bitrate
    )
}
