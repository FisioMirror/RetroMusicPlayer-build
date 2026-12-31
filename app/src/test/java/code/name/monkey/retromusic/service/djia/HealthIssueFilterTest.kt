package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Test

class HealthIssueFilterTest {

    @Test
    fun coverScanConservaSoloPortadas() {
        val issues = listOf(
            issue(1, LibraryHealthAnalyzer.IssueType.NO_COVER),
            issue(2, LibraryHealthAnalyzer.IssueType.LOW_RES_COVER),
            issue(3, LibraryHealthAnalyzer.IssueType.NO_LYRICS),
            issue(4, LibraryHealthAnalyzer.IssueType.CORRUPTED)
        )

        assertEquals(
            listOf(1L, 2L),
            filterHealthIssues(issues, coverScan = true).map { it.songId }
        )
    }

    @Test
    fun saludGeneralConservaTodosLosIssues() {
        val issues = listOf(
            issue(1, LibraryHealthAnalyzer.IssueType.NO_COVER),
            issue(2, LibraryHealthAnalyzer.IssueType.NO_LYRICS)
        )

        assertEquals(issues, filterHealthIssues(issues, coverScan = false))
    }

    private fun issue(id: Long, type: LibraryHealthAnalyzer.IssueType) =
        LibraryHealthAnalyzer.HealthIssue(
            songId = id,
            title = "Título $id",
            artist = "Artista",
            filePath = "/tmp/$id.mp3",
            type = type,
            severity = LibraryHealthAnalyzer.Severity.WARNING,
            detail = "Detalle"
        )
}
