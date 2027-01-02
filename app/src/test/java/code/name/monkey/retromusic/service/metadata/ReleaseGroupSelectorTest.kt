package code.name.monkey.retromusic.service.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseGroupSelectorTest {

    private fun release(
        id: String,
        title: String,
        type: String = "Album",
        year: Int = 2020
    ) = ReleaseGroupSelector.ReleaseInfo(
        id = id,
        title = title,
        type = type,
        year = year
    )

    @Test
    fun `selectBestRelease returns null for empty list`() {
        assertNull(ReleaseGroupSelector.selectBestRelease(emptyList()))
    }

    @Test
    fun `selectBestRelease returns single release`() {
        val r = release("1", "Song", year = 2020)
        val result = ReleaseGroupSelector.selectBestRelease(listOf(r))
        assertNotNull(result)
        assertEquals("1", result!!.selected.id)
        assertEquals(2020, result.originalYear)
        assertEquals(2020, result.releaseYear)
        assertFalse(result.isReissue)
    }

    @Test
    fun `selectBestRelease prefers original over reissue`() {
        val original = release("1", "Song", year = 2020)
        val remaster = release("2", "Song (Remastered)", year = 2023)
        val result = ReleaseGroupSelector.selectBestRelease(listOf(remaster, original))
        assertNotNull(result)
        assertEquals("1", result!!.selected.id)
        assertEquals(2020, result.originalYear)
        assertEquals(2020, result.releaseYear)
        assertFalse(result.isReissue)
    }

    @Test
    fun `selectBestRelease prefers older year among originals`() {
        val r2020 = release("1", "Song", year = 2020)
        val r2022 = release("2", "Song", year = 2022)
        val result = ReleaseGroupSelector.selectBestRelease(listOf(r2022, r2020))
        assertNotNull(result)
        assertEquals("1", result!!.selected.id)
        assertEquals(2020, result.releaseYear)
    }

    @Test
    fun `selectBestRelease deprioritizes live versions`() {
        val studio = release("1", "Song", year = 2020)
        val live = release("2", "Song (Live)", year = 2021)
        val result = ReleaseGroupSelector.selectBestRelease(listOf(live, studio))
        assertNotNull(result)
        assertEquals("1", result!!.selected.id)
    }

    @Test
    fun `selectBestRelease deprioritizes acoustic versions`() {
        val original = release("1", "Song", year = 2020)
        val acoustic = release("2", "Song (Acústico)", year = 2021)
        val result = ReleaseGroupSelector.selectBestRelease(listOf(acoustic, original))
        assertNotNull(result)
        assertEquals("1", result!!.selected.id)
    }

    @Test
    fun `selectBestRelease falls back to reissue when no original`() {
        val remaster = release("1", "Song (Remastered)", year = 2023)
        val deluxe = release("2", "Song (Deluxe)", year = 2024)
        val result = ReleaseGroupSelector.selectBestRelease(listOf(deluxe, remaster))
        assertNotNull(result)
        // Both are reissues, should pick the one with earlier year
        assertEquals(2023, result!!.releaseYear)
        assertTrue(result.isReissue)
    }

    @Test
    fun `filterReleases excludes reissues when requested`() {
        val original = release("1", "Song", year = 2020)
        val remaster = release("2", "Song (Remastered)", year = 2023)
        val filtered = ReleaseGroupSelector.filterReleases(
            listOf(original, remaster),
            includeReissues = false
        )
        assertEquals(1, filtered.size)
        assertEquals("1", filtered[0].id)
    }

    @Test
    fun `filterReleases excludes live when requested`() {
        val studio = release("1", "Song", year = 2020)
        val live = release("2", "Song (Live)", year = 2021)
        val filtered = ReleaseGroupSelector.filterReleases(
            listOf(studio, live),
            includeLive = false
        )
        assertEquals(1, filtered.size)
        assertEquals("1", filtered[0].id)
    }

    @Test
    fun `originalYear returns earliest non-reissue year`() {
        val releases = listOf(
            release("1", "Song", year = 2020),
            release("2", "Song (Remastered)", year = 2023),
            release("3", "Song (Deluxe)", year = 2024)
        )
        assertEquals(2020, ReleaseGroupSelector.originalYear(releases))
    }

    @Test
    fun `originalYear returns 0 when no valid year`() {
        val releases = listOf(
            release("1", "Song", year = 0),
            release("2", "Song (Remastered)", year = 0)
        )
        assertEquals(0, ReleaseGroupSelector.originalYear(releases))
    }

    @Test
    fun `isReissueOf detects remaster as reissue`() {
        val original = release("1", "Song", year = 2020)
        val remaster = release("2", "Song (Remastered)", year = 2023)
        assertTrue(ReleaseGroupSelector.isReissueOf(original, remaster))
    }

    @Test
    fun `isReissueOf returns false for same release`() {
        val r = release("1", "Song", year = 2020)
        assertFalse(ReleaseGroupSelector.isReissueOf(r, r))
    }

    @Test
    fun `isReissueOf returns false for different titles`() {
        val original = release("1", "Song A", year = 2020)
        val other = release("2", "Song B (Remastered)", year = 2023)
        assertFalse(ReleaseGroupSelector.isReissueOf(original, other))
    }

    @Test
    fun `ReleaseInfo isReissue detects remaster`() {
        val r = release("1", "Song (Remastered)", year = 2023)
        assertTrue(r.isReissue)
    }

    @Test
    fun `ReleaseInfo isReissue detects deluxe`() {
        val r = release("1", "Song (Deluxe Edition)", year = 2023)
        assertTrue(r.isReissue)
    }

    @Test
    fun `ReleaseInfo isLive detects live`() {
        val r = release("1", "Song (Live)", year = 2023)
        assertTrue(r.isLive)
    }

    @Test
    fun `ReleaseInfo isAcoustic detects acoustic`() {
        val r = release("1", "Song (Acústico)", year = 2023)
        assertTrue(r.isAcoustic)
    }

    @Test
    fun `ReleaseInfo isSingle detects single type`() {
        val r = release("1", "Song", type = "Single", year = 2023)
        assertTrue(r.isSingle)
    }

    @Test
    fun `ReleaseInfo isEp detects EP type`() {
        val r = release("1", "Song", type = "EP", year = 2023)
        assertTrue(r.isEp)
    }
}
