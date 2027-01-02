package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumTransitionDetectorTest {
    private fun song(
        albumId: Long = 1L,
        track: Int = 1,
        title: String = "Title",
        album: String = "Album"
    ) = Song(
        id = track.toLong(),
        title = title,
        trackNumber = track,
        year = 2020,
        duration = 180_000L,
        data = "/music/$track.mp3",
        dateModified = 0L,
        albumId = albumId,
        albumName = album,
        artistId = 1L,
        artistName = "Artist",
        composer = "",
        albumArtist = "Artist"
    )

    @Test
    fun detectsContinuousAlbumAndAlbumOpening() {
        assertEquals(
            AlbumTransition.CONTINUOUS_ALBUM,
            AlbumTransitionDetector.classify(song(track = 2), song(track = 3))
        )
        assertEquals(
            AlbumTransition.ALBUM_OPENING,
            AlbumTransitionDetector.classify(song(albumId = 1, track = 8), song(albumId = 2, track = 1))
        )
    }

    @Test
    fun detectsEndingWhenAlbumLengthIsKnown() {
        assertEquals(
            AlbumTransition.ALBUM_ENDING,
            AlbumTransitionDetector.classify(
                current = song(albumId = 1, track = 10),
                next = song(albumId = 2, track = 4),
                currentAlbumTrackCount = 10
            )
        )
    }

    @Test
    fun endingRequiresKnownAlbumLength() {
        assertEquals(
            AlbumTransition.ALBUM_TRANSITION,
            AlbumTransitionDetector.classify(
                current = song(albumId = 1, track = 10),
                next = song(albumId = 2, track = 4)
            )
        )
        assertTrue(
            AlbumTransitionDetector.shouldCrossfade(
                current = song(albumId = 1, track = 10),
                next = song(albumId = 2, track = 4),
                currentAlbumTrackCount = 10
            )
        )
    }

    @Test
    fun protectsContinuousAndSpecialMixesButAllowsAlbumChanges() {
        assertFalse(AlbumTransitionDetector.shouldCrossfade(song(track = 2), song(track = 3)))
        assertFalse(
            AlbumTransitionDetector.shouldCrossfade(
                song(title = "DJ Mix", album = "Live set"),
                song(albumId = 2, track = 1)
            )
        )
        assertTrue(
            AlbumTransitionDetector.shouldCrossfade(
                song(albumId = 1, track = 10),
                song(albumId = 2, track = 1)
            )
        )
    }
}
