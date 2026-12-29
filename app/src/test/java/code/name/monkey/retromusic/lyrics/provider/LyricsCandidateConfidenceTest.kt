package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.service.metadata.ConfidenceLevel
import code.name.monkey.retromusic.service.metadata.SignalKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsCandidateConfidenceTest {
    private fun candidate(durationSec: Double) = LyricsCandidate(
        source = LyricsSource.LRCLIB,
        remoteId = 1L,
        trackName = "Song",
        artistName = "Artist",
        albumName = "Album",
        durationSec = durationSec,
        hasPlain = true,
        hasSynced = true,
        hasWordSync = false,
        instrumental = false
    )

    @Test
    fun `candidata coerente usa el score multi senal`() {
        val report = LyricsCandidateConfidence.report(
            candidate = candidate(200.0),
            localTitle = "Song",
            localArtist = "Artist",
            localAlbum = "Album",
            localDurationSeconds = 200
        )

        assertEquals(ConfidenceLevel.HIGH, report.level)
        assertTrue(report.score >= 80)
    }

    @Test
    fun `duracion incompatible fuerza revision`() {
        val report = LyricsCandidateConfidence.report(
            candidate = candidate(300.0),
            localTitle = "Song",
            localArtist = "Artist",
            localAlbum = "Album",
            localDurationSeconds = 200
        )

        assertEquals(ConfidenceLevel.LOW, report.level)
        assertTrue(SignalKind.DURATION in report.vetoes)
    }
}
