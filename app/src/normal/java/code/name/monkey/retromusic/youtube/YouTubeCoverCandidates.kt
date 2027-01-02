package code.name.monkey.retromusic.youtube

object YouTubeCoverCandidates {
    fun select(remoteUrls: List<String>, thumbnailUrl: String?): List<String> {
        val remote = remoteUrls.map { it.trim() }.filter { it.isNotBlank() }
        val thumbnail = thumbnailUrl?.trim()?.takeIf { it.isNotBlank() }
        return (remote + listOfNotNull(thumbnail)).distinct()
    }
}
