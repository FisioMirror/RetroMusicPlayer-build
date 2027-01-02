package code.name.monkey.retromusic.glide.artistimage

import code.name.monkey.retromusic.service.metadata.ConfidenceLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistImageAttributionTest {
    @Test
    fun exactMbidIsHighConfidence() {
        val result = ArtistImageAttribution.create(
            url = "https://img/artist.jpg",
            source = "Fanart.tv",
            localArtist = "Artist",
            candidateArtist = null,
            exactIdentity = true
        )
        assertEquals(90, result.confidence.score)
        assertEquals(ConfidenceLevel.HIGH, result.confidence.level)
    }

    @Test
    fun nameOnlyArtistMatchIsMediumConfidence() {
        val result = ArtistImageAttribution.create(
            url = "https://img/artist.jpg",
            source = "TheAudioDB",
            localArtist = "Artist",
            candidateArtist = "Artist",
            exactIdentity = false
        )
        assertTrue(result.confidence.score in 55..79)
        assertEquals(ConfidenceLevel.MEDIUM, result.confidence.level)
    }
}
