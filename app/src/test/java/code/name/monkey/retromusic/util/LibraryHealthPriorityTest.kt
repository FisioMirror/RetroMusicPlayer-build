package code.name.monkey.retromusic.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryHealthPriorityTest {

    @Test
    fun emptyLibraryScoresHundredWithNoItems() {
        val priority = LibraryHealthPriority.priorities(LibraryHealthReport())
        assertEquals(100, priority.scorePercent)
        assertTrue(priority.items.isEmpty())
    }

    @Test
    fun perfectLibraryScoresHundredWithNoItems() {
        val priority = LibraryHealthPriority.priorities(LibraryHealthReport(totalSongs = 200))
        assertEquals(100, priority.scorePercent)
        assertTrue(priority.items.isEmpty())
    }

    @Test
    fun allUnreadableLowersScoreDeterministically() {
        // Peso 10 sobre total 45 → penalización 10/45 → 1 - 0.2222 = 0.7778 → 78.
        val priority = LibraryHealthPriority.priorities(
            LibraryHealthReport(totalSongs = 100, unreadable = 100)
        )
        assertEquals(78, priority.scorePercent)
        assertEquals(1, priority.items.size)
        assertEquals(LibraryHealthPriority.ID_UNREADABLE, priority.items.first().id)
        assertEquals(100, priority.items.first().count)
        assertEquals(10, priority.items.first().weight)
        assertEquals(10f, priority.items.first().impact, 0.0001f)
    }

    @Test
    fun singleMinorIssueDoesNotDramaticallyLowerScore() {
        val priority = LibraryHealthPriority.priorities(
            LibraryHealthReport(totalSongs = 100, cleanDuplicateCount = 1)
        )
        assertEquals(100, priority.scorePercent)
        assertEquals(1, priority.items.size)
    }

    @Test
    fun allCategoriesAtMaximumClampToZero() {
        val priority = LibraryHealthPriority.priorities(
            LibraryHealthReport(
                totalSongs = 10,
                missingYear = 10,
                duplicateCount = 10,
                missingMetadata = 10,
                missingLyrics = 10,
                missingCover = 10,
                missingGenre = 10,
                missingBpm = 10,
                unreadable = 10,
                dirtyTitleCount = 10,
                cleanDuplicateCount = 10,
                versionCount = 10
            )
        )
        assertEquals(0, priority.scorePercent)
        assertEquals(11, priority.items.size)
    }

    @Test
    fun itemsAreRankedByImpactNotJustCount() {
        // missing_year: peso 2 × 50/100 = 1.0; unreadable: peso 10 × 5/100 = 0.5.
        val priority = LibraryHealthPriority.priorities(
            LibraryHealthReport(totalSongs = 100, missingYear = 50, unreadable = 5)
        )
        assertEquals(2, priority.items.size)
        assertEquals(LibraryHealthPriority.ID_MISSING_YEAR, priority.items[0].id)
        assertEquals(LibraryHealthPriority.ID_UNREADABLE, priority.items[1].id)
        assertTrue(priority.items[0].impact > priority.items[1].impact)
    }

    @Test
    fun tiesPreferHigherWeightThenStableId() {
        // dirty_title (peso 2 × 20/100 = 0.4) vs missing_cover (peso 4 × 10/100 = 0.4).
        val priority = LibraryHealthPriority.priorities(
            LibraryHealthReport(totalSongs = 100, dirtyTitleCount = 20, missingCover = 10)
        )
        assertEquals(LibraryHealthPriority.ID_MISSING_COVER, priority.items[0].id)
        assertEquals(LibraryHealthPriority.ID_DIRTY_TITLE, priority.items[1].id)
        assertEquals(priority.items[0].impact, priority.items[1].impact, 0.0001f)
    }

    @Test
    fun zeroCountCategoriesAreExcluded() {
        val priority = LibraryHealthPriority.priorities(
            LibraryHealthReport(totalSongs = 50, missingBpm = 5)

        )
        assertEquals(1, priority.items.size)
        assertEquals(LibraryHealthPriority.ID_MISSING_BPM, priority.items.first().id)
    }

    @Test
    fun duplicateAndCleanDuplicateAreSeparateSignals() {
        val priority = LibraryHealthPriority.priorities(
            LibraryHealthReport(totalSongs = 50, duplicateCount = 3, cleanDuplicateCount = 4)
        )
        val ids = priority.items.map { it.id }
        assertTrue(LibraryHealthPriority.ID_DUPLICATE in ids)
        assertTrue(LibraryHealthPriority.ID_CLEAN_DUPLICATE in ids)
        assertEquals(6, priority.items.first { it.id == LibraryHealthPriority.ID_DUPLICATE }.weight)
        assertEquals(2, priority.items.first { it.id == LibraryHealthPriority.ID_CLEAN_DUPLICATE }.weight)
    }

    @Test
    fun addingIssuesNeverRaisesScore() {
        val base = LibraryHealthReport(totalSongs = 100, missingYear = 10)
        val worse = LibraryHealthReport(
            totalSongs = 100,
            missingYear = 10,
            unreadable = 20,
            missingCover = 30
        )
        val baseScore = LibraryHealthPriority.priorities(base).scorePercent
        val worseScore = LibraryHealthPriority.priorities(worse).scorePercent
        assertTrue(worseScore <= baseScore)
        assertTrue(worseScore < 100)
    }

    @Test
    fun impactsArePositiveAndScoreWithinRange() {
        val report = LibraryHealthReport(
            totalSongs = 37,
            missingYear = 5,
            duplicateCount = 2,
            missingMetadata = 1,
            missingLyrics = 9,
            missingCover = 4,
            missingGenre = 7,
            missingBpm = 3,
            unreadable = 1,
            dirtyTitleCount = 6,
            cleanDuplicateCount = 2,
            versionCount = 8
        )
        val priority = LibraryHealthPriority.priorities(report)
        assertTrue(priority.scorePercent in 0..100)
        assertTrue(priority.items.isNotEmpty())
        assertTrue(priority.items.all { it.impact > 0f && it.count > 0 && it.weight > 0 })
        // Orden estable y determinista.
        assertEquals(priority, LibraryHealthPriority.priorities(report))
    }
}
