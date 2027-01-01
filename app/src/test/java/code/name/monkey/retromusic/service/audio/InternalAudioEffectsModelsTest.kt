package code.name.monkey.retromusic.service.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InternalAudioEffectsModelsTest {
    @Test
    fun `presets include the requested eight styles`() {
        assertEquals(
            listOf("flat", "rock", "pop", "jazz", "hip_hop", "heavy_metal", "dance", "folk"),
            EqPresets.presets.map { it.id }
        )
    }

    @Test
    fun `interpolates presets to the device band count`() {
        val levels = EqPresets.levelsForBands(EqPresets.byId("rock"), 9)
        assertEquals(9, levels.size)
        assertEquals(4f, levels.first())
        assertEquals(-2f, levels.last())
        assertEquals(2f, levels[3], 0.001f)
    }

    @Test
    fun `unknown preset falls back to flat`() {
        assertEquals("flat", EqPresets.byId("missing").id)
        assertTrue(EqPresets.levelsForBands(EqPresets.byId("missing"), 5).all { it == 0f })
    }

    @Test
    fun `waveform keeps signed pcm values centered at zero`() {
        val frames = VisualizerFrames.waveform(byteArrayOf(-128, -64, 0, 64, 127))
        assertEquals(-1f, frames[0], 0.001f)
        assertEquals(-0.5f, frames[1], 0.001f)
        assertEquals(0f, frames[2], 0.001f)
        assertEquals(0.5f, frames[3], 0.001f)
        assertTrue(frames[4] in 0.99f..1f)
    }

    @Test
    fun `fft normalizes unsigned bytes`() {
        val frames = VisualizerFrames.fft(byteArrayOf(0, 127, -1))
        assertEquals(0f, frames[0], 0.001f)
        assertEquals(127f / 255f, frames[1], 0.001f)
        assertEquals(1f, frames[2], 0.001f)
    }

    @Test
    fun `dynamics settings are clamped to safe ranges`() {
        val settings = DynamicsSettings(
            thresholdDb = -100f,
            ratio = 100f,
            attackMs = 0f,
            releaseMs = 5000f,
            makeupGainDb = 50f
        ).coerced()
        assertEquals(-60f, settings.thresholdDb)
        assertEquals(20f, settings.ratio)
        assertEquals(0.1f, settings.attackMs)
        assertEquals(1000f, settings.releaseMs)
        assertEquals(12f, settings.makeupGainDb)
    }

    @Test
    fun `visualizer style keeps intensity in range`() {
        assertEquals(0.1f, VisualizerStyle(intensity = 0f).coerced().intensity)
        assertEquals(1f, VisualizerStyle(intensity = 2f).coerced().intensity)
    }

    @Test
    fun `null frames are empty`() {
        assertTrue(VisualizerFrames.waveform(null).isEmpty())
        assertTrue(VisualizerFrames.fft(null).isEmpty())
    }
}
