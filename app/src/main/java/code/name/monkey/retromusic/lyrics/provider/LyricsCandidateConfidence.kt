package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.service.metadata.ConfidenceReport
import code.name.monkey.retromusic.service.metadata.MatchConfidence
import code.name.monkey.retromusic.service.metadata.MatchSignals

object LyricsCandidateConfidence {
    fun report(
        candidate: LyricsCandidate,
        localTitle: String,
        localArtist: String,
        localAlbum: String?,
        localDurationSeconds: Int?
    ): ConfidenceReport = MatchConfidence.score(
        MatchSignals(
            localTitle = localTitle,
            localArtist = localArtist,
            localAlbum = localAlbum,
            localDurationSeconds = localDurationSeconds,
            candidateTitle = candidate.trackName,
            candidateArtist = candidate.artistName,
            candidateAlbum = candidate.albumName,
            candidateDurationSeconds = candidate.durationSec?.toInt(),
            hasSyncedLyrics = candidate.hasSynced || candidate.hasWordSync
        )
    )
}
