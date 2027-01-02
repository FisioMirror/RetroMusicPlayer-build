package code.name.monkey.retromusic.network

import code.name.monkey.retromusic.service.metadata.AttributionConfidence
import code.name.monkey.retromusic.service.metadata.MatchConfidence
import code.name.monkey.retromusic.service.metadata.MatchSignals

object CoverCandidateConfidence {
    fun report(
        candidate: CoverCandidate,
        localTitle: String,
        localArtist: String,
        localAlbum: String? = null,
        localDurationSeconds: Int? = null
    ): AttributionConfidence {
        val metadata = MatchConfidence.score(
            MatchSignals(
                localTitle = localTitle,
                localArtist = localArtist,
                localAlbum = localAlbum,
                localDurationSeconds = localDurationSeconds,
                candidateTitle = candidate.title,
                candidateArtist = candidate.artist,
                candidateAlbum = candidate.album,
                candidateDurationSeconds = candidate.durationSeconds
            )
        )
        val exactIdentity = candidate.source.equals("CAA", ignoreCase = true) &&
            !candidate.mbid.isNullOrBlank()
        return AttributionConfidence.fromSource(candidate.source, exactIdentity, metadata)
    }
}
