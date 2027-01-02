package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.network.OnlineTrackCandidate
import java.text.Normalizer
import java.util.Locale

object MusicTextSimilarity {
    fun compact(value: String?): String = words(value).joinToString("")

    fun words(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        val normalized = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
        return normalized.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter(String::isNotBlank)
    }

    fun titleScore(first: String?, second: String?): Float {
        val a = compact(first)
        val b = compact(second)
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a == b) return 1f
        val containment = if ((a.length >= 3 && b.contains(a)) || (b.length >= 3 && a.contains(b))) {
            0.85f
        } else {
            0f
        }
        val overlap = overlap(first, second) * 0.75f
        return maxOf(containment, overlap).coerceIn(0f, 1f)
    }

    fun artistScore(first: String?, second: String?): Float {
        val a = compact(first)
        val b = compact(second)
        if (a.isEmpty() || b.isEmpty()) return 0f
        if (a == b) return 1f
        val containment = if ((a.length >= 3 && b.contains(a)) || (b.length >= 3 && a.contains(b))) {
            0.9f
        } else {
            0f
        }
        val overlap = overlap(first, second) * 0.65f
        return maxOf(containment, overlap).coerceIn(0f, 1f)
    }

    fun durationScore(firstSeconds: Int?, secondSeconds: Int?): Float {
        if (firstSeconds == null || secondSeconds == null || firstSeconds <= 0 || secondSeconds <= 0) {
            return 0.5f
        }
        val longest = maxOf(firstSeconds, secondSeconds)
        return (1f - kotlin.math.abs(firstSeconds - secondSeconds).toFloat() / longest)
            .coerceIn(0f, 1f)
    }

    private fun overlap(first: String?, second: String?): Float {
        val a = words(first).toSet()
        val b = words(second).toSet()
        if (a.isEmpty() || b.isEmpty()) return 0f
        val union = a union b
        return (a intersect b).size.toFloat() / union.size.toFloat()
    }
}

data class OnlineRecommendation(
    val candidate: OnlineTrackCandidate,
    val score: Float,
    val reason: String
)

object OnlineRecommendationPlanner {
    fun rank(
        seedTitle: String,
        seedArtist: String,
        seedDurationSeconds: Int?,
        candidates: List<OnlineTrackCandidate>,
        limit: Int = 25
    ): List<OnlineRecommendation> {
        if (limit <= 0) return emptyList()
        val seedTitleCompact = MusicTextSimilarity.compact(seedTitle)
        val seedArtistCompact = MusicTextSimilarity.compact(seedArtist)
        val seen = mutableSetOf<String>()
        return candidates.mapNotNull { candidate ->
            val title = candidate.title?.trim().orEmpty()
            val artist = candidate.artist?.trim().orEmpty()
            if (title.isBlank() || artist.isBlank()) return@mapNotNull null
            if (
                MusicTextSimilarity.compact(title) == seedTitleCompact &&
                MusicTextSimilarity.compact(artist) == seedArtistCompact
            ) {
                return@mapNotNull null
            }
            val artistScore = MusicTextSimilarity.artistScore(seedArtist, artist)
            val titleScore = MusicTextSimilarity.titleScore(seedTitle, title)
            val durationScore = MusicTextSimilarity.durationScore(
                seedDurationSeconds,
                candidate.durationSeconds
            )
            val score = (artistScore * 0.55f + titleScore * 0.25f + durationScore * 0.20f)
                .coerceIn(0f, 1f)
            val reason = when {
                artistScore >= 0.8f -> "Del mismo artista"
                titleScore >= 0.6f -> "Título relacionado"
                else -> "Descubrimiento online"
            }
            OnlineRecommendation(candidate, score, reason)
        }.filter { recommendation ->
            val candidate = recommendation.candidate
            seen.add(
                MusicTextSimilarity.compact(candidate.title) + "|" +
                    MusicTextSimilarity.compact(candidate.artist)
            )
        }.sortedWith(
            compareByDescending<OnlineRecommendation> { it.score }
                .thenBy { it.candidate.title.orEmpty() }
                .thenBy { it.candidate.artist.orEmpty() }
                .thenBy { it.candidate.source }
        ).take(limit)
    }
}

data class TransferTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSeconds: Int? = null
)

data class TransferMatch(
    val provider: String,
    val providerId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSeconds: Int? = null
)

enum class TransferStatus {
    MATCHED,
    NEEDS_REVIEW,
    UNMATCHED
}

data class TransferItem(
    val source: TransferTrack,
    val match: TransferMatch?,
    val score: Float,
    val status: TransferStatus
)

object PlaylistTransferPlanner {
    const val DEFAULT_THRESHOLD = 85f
    const val AMBIGUITY_MARGIN = 5f

    fun plan(
        tracks: List<TransferTrack>,
        candidatesByIndex: Map<Int, List<TransferMatch>>,
        threshold: Float = DEFAULT_THRESHOLD
    ): List<TransferItem> {
        val validThreshold = threshold.coerceIn(0f, 100f)
        return tracks.mapIndexed { index, track ->
            val ranked = candidatesByIndex[index].orEmpty().map { match ->
                val artistScore = MusicTextSimilarity.artistScore(track.artist, match.artist)
                val titleScore = MusicTextSimilarity.titleScore(track.title, match.title)
                val durationScore = MusicTextSimilarity.durationScore(
                    track.durationSeconds,
                    match.durationSeconds
                )
                val score = (artistScore * 0.50f + titleScore * 0.35f + durationScore * 0.15f) * 100f
                match to score.coerceIn(0f, 100f)
            }.sortedWith(
                compareByDescending<Pair<TransferMatch, Float>> { it.second }
                    .thenBy { it.first.providerId }
            )
            val best = ranked.firstOrNull()
            val second = ranked.getOrNull(1)
            val status = when {
                best == null -> TransferStatus.UNMATCHED
                best.second < validThreshold -> TransferStatus.NEEDS_REVIEW
                second != null && second.second >= best.second - AMBIGUITY_MARGIN ->
                    TransferStatus.NEEDS_REVIEW
                else -> TransferStatus.MATCHED
            }
            TransferItem(
                source = track,
                match = best?.first,
                score = best?.second ?: 0f,
                status = status
            )
        }
    }
}
