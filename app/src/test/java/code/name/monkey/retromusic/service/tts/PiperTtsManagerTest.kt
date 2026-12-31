package code.name.monkey.retromusic.service.tts

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import code.name.monkey.retromusic.util.PreferenceUtil

@RunWith(RobolectricTestRunner::class)
class PiperTtsManagerTest {

    @Before
    fun setUp() {
        PreferenceUtil.djVoicePiperEnabled = false
    }

    @After
    fun tearDown() {
        PreferenceUtil.djVoicePiperEnabled = false
    }

    @Test
    fun piperDesactivadoDelegaAlTtsDelSistema() {
        val fallback = FakeTtsEngine()
        val manager = PiperTtsManager(RuntimeEnvironment.getApplication(), fallback)

        manager.speak("Nota de prueba")

        assertEquals(listOf("Nota de prueba"), fallback.spoken)
        assertTrue(manager.isReady)
        manager.shutdown()
    }

    private class FakeTtsEngine : TtsEngine {
        val spoken = mutableListOf<String>()
        override val isReady: Boolean = true
        override val language: String = "es-ES"

        override fun speak(text: String) {
            spoken += text
        }

        override fun stop() = Unit
        override fun shutdown() = Unit
    }
}
