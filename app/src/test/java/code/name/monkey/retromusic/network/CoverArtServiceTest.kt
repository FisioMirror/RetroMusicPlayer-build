package code.name.monkey.retromusic.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverArtServiceTest {

    @Test
    fun `caaUrl default returns front-500`() {
        val url = CoverArtService.caaUrl("abc-123")
        assertEquals("https://coverartarchive.org/release/abc-123/front-500", url)
    }

    @Test
    fun `caaUrl with resolution 1200`() {
        val url = CoverArtService.caaUrl("abc-123", 1200)
        assertEquals("https://coverartarchive.org/release/abc-123/front-1200", url)
    }

    @Test
    fun `caaUrl trims mbid`() {
        val url = CoverArtService.caaUrl("  abc-123  ")
        assertEquals("https://coverartarchive.org/release/abc-123/front-500", url)
    }

    @Test
    fun `caaUrls returns 1200 first then 500`() {
        val urls = CoverArtService.caaUrls("abc-123")
        assertEquals(2, urls.size)
        assertEquals("https://coverartarchive.org/release/abc-123/front-1200", urls[0])
        assertEquals("https://coverartarchive.org/release/abc-123/front-500", urls[1])
    }

    @Test
    fun `caaUrls trims mbid`() {
        val urls = CoverArtService.caaUrls("  abc-123  ")
        assertTrue(urls[0].contains("/release/abc-123/"))
        assertTrue(urls[1].contains("/release/abc-123/"))
    }

    @Test
    fun `coverCandidatePlan orders CAA then Deezer then iTunes`() {
        val plan = CoverArtService.coverCandidatePlan(
            mbid = "mbid-1",
            deezerUrl = "https://cdn.deezer.com/xl.jpg",
            itunesUrl = "https://is1.mzstatic.com/1000x1000bb.jpg"
        )
        assertEquals(3, plan.size)
        assertEquals("CAA", plan[0].source)
        assertEquals("https://coverartarchive.org/release/mbid-1/front-500", plan[0].url)
        assertEquals("Deezer", plan[1].source)
        assertEquals("iTunes", plan[2].source)
    }

    @Test
    fun `coverCandidatePlan uses configured CAA resolution`() {
        val plan = CoverArtService.coverCandidatePlan(
            mbid = "mbid-1",
            deezerUrl = null,
            itunesUrl = null,
            caaResolution = 1200
        )
        assertEquals("https://coverartarchive.org/release/mbid-1/front-1200", plan.single().url)
    }

    @Test
    fun `coverCandidatePlan deduplicates repeated urls keeping higher source`() {
        val plan = CoverArtService.coverCandidatePlan(
            mbid = null,
            deezerUrl = "https://img/cover.jpg",
            itunesUrl = "https://img/cover.jpg"
        )
        assertEquals(1, plan.size)
        assertEquals("Deezer", plan[0].source)
    }

    @Test
    fun `coverCandidatePlan skips blank or missing urls`() {
        val plan = CoverArtService.coverCandidatePlan(
            mbid = "  ",
            deezerUrl = " ",
            itunesUrl = null
        )
        assertTrue(plan.isEmpty())
    }
}
