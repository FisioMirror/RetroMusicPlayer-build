package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.service.staging.PlaylistDraft
import code.name.monkey.retromusic.service.staging.PlaylistDraftStatus
import code.name.monkey.retromusic.service.staging.PlaylistDraftTrack

data class PlaylistDraftSongCandidate(
    val songId: Long,
    val title: String,
    val artist: String = "",
    val album: String? = null,
    val durationSeconds: Int? = null
)

object PlaylistDraftMatcher {
    const val DEFAULT_THRESHOLD = 85f
    const val AMBIGUITY_MARGIN = 5f

    fun match(
        draft: PlaylistDraft,
        candidates: List<PlaylistDraftSongCandidate>,
        threshold: Float = DEFAULT_THRESHOLD,
        force: Boolean = false
    ): PlaylistDraft {
        val validThreshold = threshold.coerceIn(0f, 100f)
        val validCandidates = candidates.filter { it.title.isNotBlank() }
        return draft.copy(
            tracks = draft.tracks.map { track ->
                if (track.status == PlaylistDraftStatus.EXCLUDED ||
                    (!force && track.status == PlaylistDraftStatus.MATCHED && track.matchedSongId != null)
                ) {
                    return@map track
                }
                val ranked = validCandidates.map { candidate ->
                    candidate to score(track, candidate)
                }.sortedWith(
                    compareByDescending<Pair<PlaylistDraftSongCandidate, Float>> { it.second }
                        .thenBy { it.first.songId }
                )
                val best = ranked.firstOrNull()
                val second = ranked.getOrNull(1)
                val status = when {
                    best == null -> PlaylistDraftStatus.UNMATCHED
                    best.second < validThreshold -> PlaylistDraftStatus.NEEDS_REVIEW
                    second != null && second.second >= best.second - AMBIGUITY_MARGIN ->
                        PlaylistDraftStatus.NEEDS_REVIEW
                    else -> PlaylistDraftStatus.MATCHED
                }
                track.copy(
                    status = status,
                    score = best?.second ?: 0f,
                    matchedSongId = best?.first?.songId,
                    note = null
                )
            }
        )
    }

    fun score(track: PlaylistDraftTrack, candidate: PlaylistDraftSongCandidate): Float {
        val artistScore = MusicTextSimilarity.artistScore(track.artist, candidate.artist)
        val titleScore = MusicTextSimilarity.titleScore(track.title, candidate.title)
        val durationScore = MusicTextSimilarity.durationScore(
            track.durationSeconds,
            candidate.durationSeconds
        )
        return ((artistScore * 0.50f + titleScore * 0.35f + durationScore * 0.15f) * 100f)
            .coerceIn(0f, 100f)
    }
}
