package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.service.djia.CrossfadeMarkerStore.Edge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CrossfadeMarkerStoreTest {

    private fun edge(intro: Long = 0, outro: Long = 200_000, dur: Long = 200_000, conf: Float = 0.9f) =
        Edge(1, intro, outro, dur, conf)

    @Test
    fun endsAtTailSilenceWhenReliable() {
        assertEquals(190_000L, CrossfadeMarkerStore.effectiveEndMs(edge(outro = 190_000), 200_000))
    }

    @Test
    fun keepsTotalWhenLowConfidenceShortSilenceOrNoData() {
        assertEquals(200_000L, CrossfadeMarkerStore.effectiveEndMs(edge(outro = 190_000, conf = 0.3f), 200_000))
        assertEquals(200_000L, CrossfadeMarkerStore.effectiveEndMs(edge(outro = 199_600), 200_000))
        assertEquals(200_000L, CrossfadeMarkerStore.effectiveEndMs(null, 200_000))
    }

    @Test
    fun neverCutsMoreThanHalfOrMismatchedDuration() {
        assertEquals(200_000L, CrossfadeMarkerStore.effectiveEndMs(edge(outro = 80_000), 200_000))
        assertEquals(260_000L, CrossfadeMarkerStore.effectiveEndMs(edge(outro = 190_000), 260_000))
    }

    @Test
    fun skipsLeadingSilenceWithPreRoll() {
        assertEquals(2_850L, CrossfadeMarkerStore.startOffsetMs(edge(intro = 3_000)))
        assertEquals(0L, CrossfadeMarkerStore.startOffsetMs(edge(intro = 400)))
        assertEquals(0L, CrossfadeMarkerStore.startOffsetMs(edge(intro = 20_000)))
    }

    @Test
    fun planMarkersCombinesBothSides() {
        assertNull(CrossfadeMarkerStore.planMarkers(null, null))
        val m = CrossfadeMarkerStore.planMarkers(edge(outro = 190_000), edge(intro = 2_000, conf = 0.7f))!!
        assertEquals(10_000L, m.outroMs)
        assertEquals(2_000L, m.introMs)
        assertEquals(0.7f, m.confidence, 0.0001f)
    }
}
