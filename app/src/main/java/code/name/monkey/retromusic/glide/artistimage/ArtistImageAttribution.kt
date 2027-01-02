package code.name.monkey.retromusic.glide.artistimage

import code.name.monkey.retromusic.service.metadata.AttributionConfidence
import code.name.monkey.retromusic.service.metadata.MatchConfidence
import code.name.monkey.retromusic.service.metadata.MatchSignals

data class ArtistImageAttribution(
    val url: String,
    val source: String,
    val confidence: AttributionConfidence
) {
    companion object {
        fun create(
            url: String,
            source: String,
            localArtist: String,
            candidateArtist: String?,
            exactIdentity: Boolean
        ): ArtistImageAttribution {
            val metadata = MatchConfidence.score(
                MatchSignals(
                    localArtist = localArtist,
                    candidateArtist = candidateArtist
                )
            )
            return ArtistImageAttribution(
                url = url,
                source = source,
                confidence = AttributionConfidence.fromSource(source, exactIdentity, metadata)
            )
        }
    }
}
