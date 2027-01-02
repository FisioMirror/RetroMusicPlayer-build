package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.network.OnlineTrackCandidate
import code.name.monkey.retromusic.service.djia.MusicTextSimilarity
import kotlin.math.abs

data class PendingTagRetryMatch(
    val candidate: OnlineTrackCandidate,
    val score: Float
)

object PendingTagRetryPolicy {
    const val DURATION_TOLERANCE_SECONDS = 3
    const val MAX_BACKOFF_MS = 30 * 60 * 1000L
    private const val BASE_BACKOFF_MS = 60 * 1000L
    private const val MAX_CANDIDATES = 5

    fun durationMatches(localSeconds: Int?, candidateSeconds: Int?): Boolean {
        if (localSeconds == null || localSeconds <= 0) return true
        if (candidateSeconds == null || candidateSeconds <= 0) return false
        return abs(localSeconds.toLong() - candidateSeconds.toLong()) <=
            DURATION_TOLERANCE_SECONDS
    }

    fun backoffDelayMs(attempt: Int): Long {
        var delay = BASE_BACKOFF_MS
        repeat((attempt - 1).coerceIn(0, 10)) {
            delay = (delay * 2L).coerceAtMost(MAX_BACKOFF_MS)
        }
        return delay.coerceAtMost(MAX_BACKOFF_MS)
    }

    fun rank(
        title: String,
        artist: String,
        localDurationSeconds: Int?,
        candidates: List<OnlineTrackCandidate>
    ): List<PendingTagRetryMatch> {
        if (title.isBlank()) return emptyList()
        return candidates.asSequence()
            .filter { candidate ->
                !candidate.title.isNullOrBlank() &&
                    durationMatches(localDurationSeconds, candidate.durationSeconds)
            }
            .map { candidate ->
                val artistScore = MusicTextSimilarity.artistScore(artist, candidate.artist)
                val titleScore = MusicTextSimilarity.titleScore(title, candidate.title)
                val durationScore = MusicTextSimilarity.durationScore(
                    localDurationSeconds,
                    candidate.durationSeconds
                )
                val score = ((artistScore * 0.50f + titleScore * 0.35f + durationScore * 0.15f) * 100f)
                    .coerceIn(0f, 100f)
                PendingTagRetryMatch(candidate, score)
            }
            .sortedWith(
                compareByDescending<PendingTagRetryMatch> { it.score }
                    .thenBy { it.candidate.title.orEmpty() }
                    .thenBy { it.candidate.artist.orEmpty() }
                    .thenBy { it.candidate.source }
            )
            .distinctBy {
                listOf(it.candidate.title, it.candidate.artist, it.candidate.album)
            }
            .take(MAX_CANDIDATES)
            .toList()
    }
}
