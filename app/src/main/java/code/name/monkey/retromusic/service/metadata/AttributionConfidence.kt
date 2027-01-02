package code.name.monkey.retromusic.service.metadata

import kotlin.math.min
import kotlin.math.roundToInt

data class AttributionConfidence(
    val source: String,
    val score: Int,
    val level: ConfidenceLevel,
    val exactIdentity: Boolean
) {
    companion object {
        fun fromSource(
            source: String,
            exactIdentity: Boolean,
            metadata: ConfidenceReport?
        ): AttributionConfidence {
            val base = when (source.lowercase()) {
                "caa" -> if (exactIdentity) 95 else 50
                "fanart.tv" -> if (exactIdentity) 90 else 55
                "theaudiodb" -> if (exactIdentity) 85 else 50
                "deezer" -> 62
                "itunes" -> 58
                else -> 40
            }
            val metadataScore = metadata?.takeIf { it.contributions.isNotEmpty() }?.score
            val combined = if (exactIdentity || metadataScore == null) {
                base
            } else {
                (base * 0.35 + metadataScore * 0.65).roundToInt()
            }
            val score = when {
                metadata?.vetoes?.isNotEmpty() == true -> min(combined, 54)
                !exactIdentity -> min(combined, 79)
                else -> combined
            }
            val level = when {
                score >= 80 -> ConfidenceLevel.HIGH
                score >= 55 -> ConfidenceLevel.MEDIUM
                else -> ConfidenceLevel.LOW
            }
            return AttributionConfidence(source, score.coerceIn(0, 100), level, exactIdentity)
        }
    }
}
