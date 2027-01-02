package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthIssueActionPlannerTest {

    private fun makeIssue(
        type: LibraryHealthAnalyzer.IssueType,
        severity: LibraryHealthAnalyzer.Severity = LibraryHealthAnalyzer.Severity.WARNING
    ) = LibraryHealthAnalyzer.HealthIssue(
        songId = 1L,
        title = "Test Song",
        artist = "Test Artist",
        filePath = "/music/test.mp3",
        type = type,
        severity = severity,
        detail = "Test detail"
    )

    @Test
    fun `planForIssue NO_COVER suggests fetch cover as primary`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.NO_COVER)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        assertNotNull(plan.primaryAction)
        assertEquals(HealthIssueActionPlanner.ActionType.FETCH_COVER, plan.primaryAction!!.type)
        assertEquals(1, plan.primaryAction!!.priority)
    }

    @Test
    fun `planForIssue LOW_RES_COVER suggests fetch cover HD`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.LOW_RES_COVER)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        assertEquals(HealthIssueActionPlanner.ActionType.FETCH_COVER, plan.primaryAction!!.type)
        assertTrue(plan.primaryAction!!.label.contains("HD"))
    }

    @Test
    fun `planForIssue NO_LYRICS suggests fetch lyrics`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.NO_LYRICS)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        assertEquals(HealthIssueActionPlanner.ActionType.FETCH_LYRICS, plan.primaryAction!!.type)
    }

    @Test
    fun `planForIssue LOW_BITRATE suggests reencode`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.LOW_BITRATE)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        assertEquals(HealthIssueActionPlanner.ActionType.REENCODE, plan.primaryAction!!.type)
    }

    @Test
    fun `planForIssue DIRTY_NAME suggests rename`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.DIRTY_NAME)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        assertEquals(HealthIssueActionPlanner.ActionType.RENAME_FILE, plan.primaryAction!!.type)
    }

    @Test
    fun `planForIssue CORRUPTED suggests mark unreadable`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.CORRUPTED,
            LibraryHealthAnalyzer.Severity.CRITICAL)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        assertEquals(HealthIssueActionPlanner.ActionType.MARK_UNREADABLE, plan.primaryAction!!.type)
        assertTrue(plan.primaryAction!!.requiresConfirmation)
        assertTrue(plan.hasDestructiveAction)
    }

    @Test
    fun `planForIssue always includes dismiss action`() {
        val issueTypes = LibraryHealthAnalyzer.IssueType.values()
        for (type in issueTypes) {
            val issue = makeIssue(type)
            val plan = HealthIssueActionPlanner.planForIssue(issue)
            assertTrue("Issue type $type should have dismiss action",
                plan.actions.any { it.type == HealthIssueActionPlanner.ActionType.DISMISS })
        }
    }

    @Test
    fun `planForIssue actions are sorted by priority`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.NO_COVER)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        val priorities = plan.actions.map { it.priority }
        assertEquals(priorities.sorted(), priorities)
    }

    @Test
    fun `planForIssues groups by type`() {
        val issues = listOf(
            makeIssue(LibraryHealthAnalyzer.IssueType.NO_COVER),
            makeIssue(LibraryHealthAnalyzer.IssueType.NO_COVER),
            makeIssue(LibraryHealthAnalyzer.IssueType.NO_LYRICS)
        )
        val plans = HealthIssueActionPlanner.planForIssues(issues)
        assertEquals(2, plans.size)
        assertEquals(2, plans[LibraryHealthAnalyzer.IssueType.NO_COVER]!!.size)
        assertEquals(1, plans[LibraryHealthAnalyzer.IssueType.NO_LYRICS]!!.size)
    }

    @Test
    fun `summarizeActions counts primary actions`() {
        val issues = listOf(
            makeIssue(LibraryHealthAnalyzer.IssueType.NO_COVER),
            makeIssue(LibraryHealthAnalyzer.IssueType.NO_COVER),
            makeIssue(LibraryHealthAnalyzer.IssueType.NO_LYRICS)
        )
        val summary = HealthIssueActionPlanner.summarizeActions(issues)
        assertEquals(2, summary[HealthIssueActionPlanner.ActionType.FETCH_COVER])
        assertEquals(1, summary[HealthIssueActionPlanner.ActionType.FETCH_LYRICS])
    }

    @Test
    fun `summarizeActions empty for empty list`() {
        val summary = HealthIssueActionPlanner.summarizeActions(emptyList())
        assertTrue(summary.isEmpty())
    }

    @Test
    fun `all actions require confirmation by default`() {
        val issue = makeIssue(LibraryHealthAnalyzer.IssueType.NO_COVER)
        val plan = HealthIssueActionPlanner.planForIssue(issue)
        for (action in plan.actions) {
            if (action.type != HealthIssueActionPlanner.ActionType.DISMISS) {
                assertTrue("Action ${action.type} should require confirmation",
                    action.requiresConfirmation)
            }
        }
    }

    @Test
    fun `no destructive action for non-corrupted issues`() {
        val issueTypes = LibraryHealthAnalyzer.IssueType.values().filter {
            it != LibraryHealthAnalyzer.IssueType.CORRUPTED
        }
        for (type in issueTypes) {
            val issue = makeIssue(type)
            val plan = HealthIssueActionPlanner.planForIssue(issue)
            assertTrue("Issue type $type should not have destructive action",
                !plan.hasDestructiveAction)
        }
    }
}
