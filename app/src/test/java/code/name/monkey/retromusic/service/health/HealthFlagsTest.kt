package code.name.monkey.retromusic.service.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthFlagsTest {

    @Test
    fun `clean flags have no issues`() {
        val flags = HealthFlags(songId = 1L)
        assertFalse(flags.hasAnyIssue)
        assertEquals(0, flags.issueCount)
        assertEquals(HealthFlags.Severity.NONE, flags.maxSeverity)
        assertFalse(flags.requiresAction)
    }

    @Test
    fun `flags with no cover has info severity`() {
        val flags = HealthFlags(songId = 1L, hasNoCover = true)
        assertTrue(flags.hasAnyIssue)
        assertEquals(1, flags.issueCount)
        assertEquals(HealthFlags.Severity.INFO, flags.maxSeverity)
        assertTrue(flags.requiresAction)
    }

    @Test
    fun `flags with corrupted has critical severity`() {
        val flags = HealthFlags(songId = 1L, isCorrupted = true)
        assertEquals(HealthFlags.Severity.CRITICAL, flags.maxSeverity)
    }

    @Test
    fun `flags with low bitrate has warning severity`() {
        val flags = HealthFlags(songId = 1L, hasLowBitrate = true)
        assertEquals(HealthFlags.Severity.WARNING, flags.maxSeverity)
    }

    @Test
    fun `maxSeverity returns highest among issues`() {
        val flags = HealthFlags(
            songId = 1L,
            hasNoCover = true,      // INFO
            hasLowBitrate = true,   // WARNING
            isCorrupted = true      // CRITICAL
        )
        assertEquals(HealthFlags.Severity.CRITICAL, flags.maxSeverity)
    }

    @Test
    fun `issueCount counts active issues`() {
        val flags = HealthFlags(
            songId = 1L,
            hasNoCover = true,
            hasNoLyrics = true,
            hasLowBitrate = true
        )
        assertEquals(3, flags.issueCount)
    }

    @Test
    fun `fromIssues creates flags correctly`() {
        val flags = HealthFlags.fromIssues(
            songId = 1L,
            issues = listOf(
                HealthFlags.IssueType.NO_COVER,
                HealthFlags.IssueType.LOW_BITRATE
            )
        )
        assertTrue(flags.hasNoCover)
        assertTrue(flags.hasLowBitrate)
        assertFalse(flags.hasNoLyrics)
        assertFalse(flags.isCorrupted)
    }

    @Test
    fun `filterByType returns correct result`() {
        val flags = HealthFlags(songId = 1L, hasNoCover = true, hasLowBitrate = true)
        assertTrue(flags.filterByType(HealthFlags.IssueType.NO_COVER))
        assertTrue(flags.filterByType(HealthFlags.IssueType.LOW_BITRATE))
        assertFalse(flags.filterByType(HealthFlags.IssueType.NO_LYRICS))
        assertFalse(flags.filterByType(HealthFlags.IssueType.CORRUPTED))
    }

    @Test
    fun `activeIssueTypes returns all active types`() {
        val flags = HealthFlags(
            songId = 1L,
            hasNoCover = true,
            hasDirtyName = true,
            isCorrupted = true
        )
        val types = flags.activeIssueTypes()
        assertEquals(3, types.size)
        assertTrue(HealthFlags.IssueType.NO_COVER in types)
        assertTrue(HealthFlags.IssueType.DIRTY_NAME in types)
        assertTrue(HealthFlags.IssueType.CORRUPTED in types)
    }

    @Test
    fun `merge keeps more recent flags`() {
        val old = HealthFlags(songId = 1L, hasNoCover = true, lastScannedAt = 1000L)
        val new = HealthFlags(songId = 1L, hasLowBitrate = true, lastScannedAt = 2000L)
        val merged = old.merge(new)
        assertEquals(2000L, merged.lastScannedAt)
        assertTrue(merged.hasLowBitrate)
        assertFalse(merged.hasNoCover) // El nuevo no tiene este issue
    }

    @Test
    fun `merge keeps current when other is older`() {
        val old = HealthFlags(songId = 1L, hasNoCover = true, lastScannedAt = 2000L)
        val new = HealthFlags(songId = 1L, hasLowBitrate = true, lastScannedAt = 1000L)
        val merged = old.merge(new)
        assertEquals(2000L, merged.lastScannedAt)
        assertTrue(merged.hasNoCover)
    }

    @Test
    fun `merge returns this for different songId`() {
        val flags1 = HealthFlags(songId = 1L, hasNoCover = true)
        val flags2 = HealthFlags(songId = 2L, hasLowBitrate = true)
        val merged = flags1.merge(flags2)
        assertEquals(1L, merged.songId)
        assertTrue(merged.hasNoCover)
    }

    @Test
    fun `collection healthScore is 100 when no issues`() {
        val flags = listOf(
            HealthFlags(songId = 1L),
            HealthFlags(songId = 2L)
        )
        val collection = HealthFlagsCollection.fromFlags(flags)
        assertEquals(100, collection.healthScore)
    }

    @Test
    fun `collection healthScore decreases with issues`() {
        val flags = listOf(
            HealthFlags(songId = 1L, isCorrupted = true),  // CRITICAL = 3
            HealthFlags(songId = 2L, hasLowBitrate = true), // WARNING = 2
            HealthFlags(songId = 3L) // NONE = 0
        )
        val collection = HealthFlagsCollection.fromFlags(flags)
        assertTrue(collection.healthScore < 100)
        assertTrue(collection.healthScore >= 0)
    }

    @Test
    fun `collection counts songs by severity`() {
        val flags = listOf(
            HealthFlags(songId = 1L, isCorrupted = true),
            HealthFlags(songId = 2L, hasLowBitrate = true),
            HealthFlags(songId = 3L, hasNoCover = true),
            HealthFlags(songId = 4L)
        )
        val collection = HealthFlagsCollection.fromFlags(flags)
        assertEquals(4, collection.totalSongs)
        assertEquals(3, collection.songsWithIssues)
        assertEquals(1, collection.criticalSongs)
        assertEquals(1, collection.warningSongs)
        assertEquals(1, collection.infoSongs)
    }

    @Test
    fun `collection filterByType returns matching flags`() {
        val flags = listOf(
            HealthFlags(songId = 1L, hasNoCover = true),
            HealthFlags(songId = 2L, hasLowBitrate = true),
            HealthFlags(songId = 3L, hasNoCover = true)
        )
        val collection = HealthFlagsCollection.fromFlags(flags)
        val noCoverFlags = collection.filterByType(HealthFlags.IssueType.NO_COVER)
        assertEquals(2, noCoverFlags.size)
    }

    @Test
    fun `collection filterByMinSeverity returns flags at or above`() {
        val flags = listOf(
            HealthFlags(songId = 1L, hasNoCover = true),    // INFO
            HealthFlags(songId = 2L, hasLowBitrate = true), // WARNING
            HealthFlags(songId = 3L, isCorrupted = true)    // CRITICAL
        )
        val collection = HealthFlagsCollection.fromFlags(flags)
        val warningPlus = collection.filterByMinSeverity(HealthFlags.Severity.WARNING)
        assertEquals(2, warningPlus.size)
    }
}
