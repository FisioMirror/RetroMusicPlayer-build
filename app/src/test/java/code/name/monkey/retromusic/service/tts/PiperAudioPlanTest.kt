package code.name.monkey.retromusic.service.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PiperAudioPlanTest {
    @Test
    fun chunksAreBoundedAndCoverTheWholeSignal() {
        assertEquals(PiperAudioPlan.CHUNK_FRAMES, PiperAudioPlan.chunkEnd(0, PiperAudioPlan.CHUNK_FRAMES * 2))
        assertEquals(PiperAudioPlan.CHUNK_FRAMES + 10, PiperAudioPlan.chunkEnd(PiperAudioPlan.CHUNK_FRAMES, PiperAudioPlan.CHUNK_FRAMES + 10))
        assertEquals(10, PiperAudioPlan.chunkEnd(10, 10))
    }

    @Test
    fun rejectsEmptyInvalidAndNonFiniteAudio() {
        assertFalse(PiperAudioPlan.isPlayable(null, 22_050))
        assertFalse(PiperAudioPlan.isPlayable(FloatArray(0), 22_050))
        assertFalse(PiperAudioPlan.isPlayable(floatArrayOf(0f), 0))
        assertFalse(PiperAudioPlan.isPlayable(floatArrayOf(Float.NaN), 22_050))
        assertTrue(PiperAudioPlan.isPlayable(floatArrayOf(0f, 0.5f, -0.5f), 22_050))
    }
}
