package code.name.monkey.retromusic.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistMismatchDetectionTest {
    @Test
    fun detectsDifferentArtistsWhenTitleAndConfidenceAreStrong() {
        assertTrue(
            hasHighConfidenceArtistMismatch(
                currentTitle = "Canción",
                currentArtist = "Artista viejo",
                identified = identifiedTrack(title = "Cancion", artist = "Artista nuevo")
            )
        )
    }

    @Test
    fun doesNotFlagWeakMatchesOrDifferentTitles() {
        assertFalse(
            hasHighConfidenceArtistMismatch(
                currentTitle = "Canción",
                currentArtist = "Artista viejo",
                identified = identifiedTrack(
                    title = "Cancion",
                    artist = "Artista nuevo",
                    score = 84f
                )
            )
        )
        assertFalse(
            hasHighConfidenceArtistMismatch(
                currentTitle = "Canción",
                currentArtist = "Artista viejo",
                identified = identifiedTrack(title = "Otra canción", artist = "Artista nuevo")
            )
        )
    }

    @Test
    fun doesNotFlagEquivalentArtistNames() {
        assertFalse(
            hasHighConfidenceArtistMismatch(
                currentTitle = "Canción",
                currentArtist = "Beyoncé",
                identified = identifiedTrack(title = "Cancion", artist = "Beyonce")
            )
        )
    }

    @Test
    fun doesNotFlagAnArtistAlreadyListedAsAFeaturedCredit() {
        assertFalse(
            hasHighConfidenceArtistMismatch(
                currentTitle = "Canción",
                currentArtist = "Artista viejo feat. Artista nuevo",
                identified = identifiedTrack(title = "Cancion", artist = "Artista nuevo")
            )
        )
    }

    private fun identifiedTrack(
        title: String,
        artist: String,
        score: Float = 85f
    ) = IdentifiedTrack(
        acoustId = null,
        mbid = null,
        title = title,
        artist = artist,
        album = null,
        genre = null,
        year = null,
        score = score,
        durationSeconds = 180
    )
}
