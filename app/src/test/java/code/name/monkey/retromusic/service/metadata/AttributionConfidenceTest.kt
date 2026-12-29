package code.name.monkey.retromusic.service.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttributionConfidenceTest {
    @Test
    fun exactReleaseIsHighConfidence() {
        val result = AttributionConfidence.fromSource("CAA", true, null)
        assertEquals(95, result.score)
        assertEquals(ConfidenceLevel.HIGH, result.level)
    }

    @Test
    fun nameOnlyMatchCannotBeHighConfidence() {
        val metadata = MatchConfidence.score(
            MatchSignals(localTitle = "Album", candidateTitle = "Album")
        )
        val result = AttributionConfidence.fromSource("Deezer", false, metadata)
        assertTrue(result.score in 55..79)
        assertEquals(ConfidenceLevel.MEDIUM, result.level)
    }

    @Test
    fun conflictingDurationForcesReview() {
        val metadata = MatchConfidence.score(
            MatchSignals(
                localDurationSeconds = 120,
                candidateDurationSeconds = 180
            )
        )
        val result = AttributionConfidence.fromSource("CAA", true, metadata)
        assertEquals(54, result.score)
        assertEquals(ConfidenceLevel.LOW, result.level)
    }
}
