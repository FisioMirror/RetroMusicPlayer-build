package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DjIaEngineTest {
    @Test
    fun liveCommandsIncreaseAndDecreaseEnergy() {
        val rules = DjIaEngine.MixRules(targetEnergy = 0.5f)
        val more = DjIaEngine.applyLiveCommand(rules, "más energía")
        val lower = DjIaEngine.applyLiveCommand(rules, "baja el ritmo")

        assertTrue(more.targetEnergy > rules.targetEnergy)
        assertTrue(lower.targetEnergy < rules.targetEnergy)
    }

    @Test
    fun detectsVersionLabelsWithoutUsingNetwork() {
        val live = DjIaEngine.detectVersion("Song", "Live at Arena")
        val acoustic = DjIaEngine.detectVersion("Song (Acoustic)")

        assertEquals("Live", live.label)
        assertEquals("Acoustic", acoustic.label)
    }

    @Test
    fun keywordAnalysisReturnsKnownMood() {
        val insight = DjIaEngine.analyzeLyrics("dance party happy feliz bailando")

        assertEquals(DjIaEngine.Mood.HAPPY, insight.mood)
        assertTrue(insight.energy > 0.5f)
    }
}
