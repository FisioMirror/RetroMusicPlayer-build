package code.name.monkey.retromusic.service.identity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackIdentityTest {

    @Test
    fun `TrackAssetId generates stable id`() {
        val asset = TrackIdentity.TrackAssetId.from("/music/song.mp3", 1024L, "abc123")
        assertEquals("/music/song.mp3|1024|abc123", asset.id)
    }

    @Test
    fun `TrackAssetId canonicalizes path`() {
        val asset = TrackIdentity.TrackAssetId.from("C:\\Music\\Song.mp3", 1024L, "hash")
        assertEquals("C:/Music/Song.mp3", asset.canonicalPath)
    }

    @Test
    fun `TrackAssetId collapses multiple slashes`() {
        val asset = TrackIdentity.TrackAssetId.from("/music//song.mp3", 1024L, "hash")
        assertEquals("/music/song.mp3", asset.canonicalPath)
    }

    @Test
    fun `CanonicalWorkId normalizes artist`() {
        val work = TrackIdentity.CanonicalWorkId.from("  ArTiSt  Name  ", "Song", 2020)
        assertEquals("artist name", work.normalizedArtist)
    }

    @Test
    fun `CanonicalWorkId normalizes title removing accents`() {
        val work = TrackIdentity.CanonicalWorkId.from("Artist", "Café con leche", 2020)
        assertEquals("cafe con leche", work.normalizedTitle)
    }

    @Test
    fun `CanonicalWorkId removes edition suffixes`() {
        val work = TrackIdentity.CanonicalWorkId.from("Artist", "Song (Remastered)", 2020)
        assertEquals("song", work.normalizedTitle)
    }

    @Test
    fun `CanonicalWorkId removes live suffix`() {
        val work = TrackIdentity.CanonicalWorkId.from("Artist", "Song (Live)", 2020)
        assertEquals("song", work.normalizedTitle)
    }

    @Test
    fun `CanonicalWorkId removes acoustic suffix`() {
        val work = TrackIdentity.CanonicalWorkId.from("Artist", "Song (Acústico)", 2020)
        assertEquals("song", work.normalizedTitle)
    }

    @Test
    fun `CanonicalWorkId generates stable id`() {
        val work = TrackIdentity.CanonicalWorkId.from("Artist", "Song", 2020)
        assertEquals("artist|song|2020", work.id)
    }

    @Test
    fun `CanonicalWorkId handles zero year`() {
        val work = TrackIdentity.CanonicalWorkId.from("Artist", "Song", 0)
        assertEquals("artist|song|0", work.id)
    }

    @Test
    fun `isSameWork returns true for same song different editions`() {
        val asset1 = "Artist" to "Song"
        val asset2 = "Artist" to "Song (Remastered)"
        assertTrue(TrackIdentity.isSameWork(asset1, asset2))
    }

    @Test
    fun `isSameWork returns true for same song different artists case`() {
        val asset1 = "The Artist" to "Song"
        val asset2 = "the artist" to "song"
        assertTrue(TrackIdentity.isSameWork(asset1, asset2))
    }

    @Test
    fun `isSameWork returns false for different songs`() {
        val asset1 = "Artist" to "Song A"
        val asset2 = "Artist" to "Song B"
        assertFalse(TrackIdentity.isSameWork(asset1, asset2))
    }

    @Test
    fun `isSameWork returns false for different artists`() {
        val asset1 = "Artist A" to "Song"
        val asset2 = "Artist B" to "Song"
        assertFalse(TrackIdentity.isSameWork(asset1, asset2))
    }

    @Test
    fun `groupByWork groups assets by canonical work`() {
        val assets = listOf(
            TrackIdentity.TrackAssetId.from("/music/song1.mp3", 1000L, "hash1") to ("Artist" to "Song"),
            TrackIdentity.TrackAssetId.from("/music/song2.flac", 2000L, "hash2") to ("Artist" to "Song (Remastered)"),
            TrackIdentity.TrackAssetId.from("/music/other.mp3", 3000L, "hash3") to ("Artist" to "Other Song")
        )
        val groups = TrackIdentity.groupByWork(assets)
        assertEquals(2, groups.size)
        // El grupo "artist|song|0" debe tener 2 assets
        val songGroup = groups.values.first { it.displayTitle == "Song" }
        assertEquals(2, songGroup.assets.size)
    }

    @Test
    fun `groupByWork preserves display info`() {
        val assets = listOf(
            TrackIdentity.TrackAssetId.from("/music/song.mp3", 1000L, "hash") to ("The Artist" to "The Song")
        )
        val groups = TrackIdentity.groupByWork(assets)
        val group = groups.values.first()
        assertEquals("The Artist", group.displayArtist)
        assertEquals("The Song", group.displayTitle)
    }
}
