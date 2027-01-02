package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.service.staging.PlaylistDraftParser
import code.name.monkey.retromusic.service.staging.PlaylistDraftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistDraftMatcherTest {

    @Test
    fun coincidenciaLocalExactaQuedaMarcadaComoMatcheada() {
        val draft = PlaylistDraftParser.parse("Artista - Canción")
        val result = PlaylistDraftMatcher.match(
            draft,
            listOf(
                PlaylistDraftSongCandidate(
                    songId = 7L,
                    title = "Canción",
                    artist = "Artista",
                    durationSeconds = 180
                )
            )
        )

        val track = result.tracks.single()
        assertEquals(PlaylistDraftStatus.MATCHED, track.status)
        assertEquals(7L, track.matchedSongId ?: -1L)
        assertTrue(track.score >= PlaylistDraftMatcher.DEFAULT_THRESHOLD)
    }

    @Test
    fun coincidenciaDudosaRequiereRevisionYNoSeConfirma() {
        val draft = PlaylistDraftParser.parse("Artista - Canción")
        val result = PlaylistDraftMatcher.match(
            draft,
            listOf(
                PlaylistDraftSongCandidate(
                    songId = 8L,
                    title = "Otra",
                    artist = "Otro",
                    durationSeconds = 20
                )
            )
        )

        val track = result.tracks.single()
        assertEquals(PlaylistDraftStatus.NEEDS_REVIEW, track.status)
        assertEquals(8L, track.matchedSongId ?: -1L)
        assertTrue(track.score < PlaylistDraftMatcher.DEFAULT_THRESHOLD)
    }

    @Test
    fun sinCandidatasQuedaSinCoincidencia() {
        val draft = PlaylistDraftParser.parse("Artista - Canción")
        val track = PlaylistDraftMatcher.match(draft, emptyList()).tracks.single()

        assertEquals(PlaylistDraftStatus.UNMATCHED, track.status)
        assertNull(track.matchedSongId)
        assertEquals(0f, track.score, 0f)
    }

    @Test
    fun coincidenciaAmbiguaRequiereRevision() {
        val draft = PlaylistDraftParser.parse("Artista - Canción")
        val candidates = listOf(
            PlaylistDraftSongCandidate(1L, "Canción", "Artista", durationSeconds = 180),
            PlaylistDraftSongCandidate(2L, "Canción", "Artista", durationSeconds = 180)
        )

        val track = PlaylistDraftMatcher.match(draft, candidates).tracks.single()

        assertEquals(PlaylistDraftStatus.NEEDS_REVIEW, track.status)
    }

    @Test
    fun preservaConfirmadasYExcluidasAlRecalcular() {
        val draft = PlaylistDraftParser.parse("A - Uno\nB - Dos\nC - Tres")
        val confirmed = draft.copy(
            tracks = draft.tracks.mapIndexed { index, track ->
                when (index) {
                    0 -> track.copy(
                        status = PlaylistDraftStatus.MATCHED,
                        matchedSongId = 1L,
                        score = 100f
                    )
                    1 -> track.copy(status = PlaylistDraftStatus.EXCLUDED)
                    else -> track
                }
            }
        )
        val result = PlaylistDraftMatcher.match(
            confirmed,
            listOf(
                PlaylistDraftSongCandidate(2L, "Dos", "B"),
                PlaylistDraftSongCandidate(3L, "Tres", "C")
            )
        )

        assertEquals(1L, result.tracks[0].matchedSongId ?: -1L)
        assertEquals(PlaylistDraftStatus.EXCLUDED, result.tracks[1].status)
        assertEquals(PlaylistDraftStatus.MATCHED, result.tracks[2].status)
        assertEquals(3L, result.tracks[2].matchedSongId ?: -1L)
    }
}
