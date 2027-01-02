package code.name.monkey.retromusic.service.djia

internal fun filterHealthIssues(
    issues: List<LibraryHealthAnalyzer.HealthIssue>,
    coverScan: Boolean
): List<LibraryHealthAnalyzer.HealthIssue> = if (coverScan) {
    issues.filter {
        it.type == LibraryHealthAnalyzer.IssueType.NO_COVER ||
            it.type == LibraryHealthAnalyzer.IssueType.LOW_RES_COVER
    }
} else {
    issues
}
