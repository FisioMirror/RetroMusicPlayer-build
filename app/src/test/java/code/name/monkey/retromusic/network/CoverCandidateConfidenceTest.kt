package code.name.monkey.retromusic.network

import code.name.monkey.retromusic.service.metadata.ConfidenceLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverCandidateConfidenceTest {
    @Test
    fun exactMusicBrainzReleaseIsHighConfidence() {
        val result = CoverCandidateConfidence.report(
            CoverCandidate(url = "https://img/cover.jpg", source = "CAA", mbid = "mbid-1"),
            localTitle = "Title",
            localArtist = "Artist"
        )
        assertEquals(95, result.score)
        assertEquals(ConfidenceLevel.HIGH, result.level)
        assertTrue(result.exactIdentity)
    }

    @Test
    fun catalogCoverUsesMetadataButRemainsReviewable() {
        val result = CoverCandidateConfidence.report(
            CoverCandidate(
                url = "https://img/cover.jpg",
                source = "Deezer",
                title = "Title",
                artist = "Artist",
                durationSeconds = 120
            ),
            localTitle = "Title",
            localArtist = "Artist",
            localDurationSeconds = 120
        )
        assertEquals(79, result.score)
        assertEquals(ConfidenceLevel.MEDIUM, result.level)
    }
}
