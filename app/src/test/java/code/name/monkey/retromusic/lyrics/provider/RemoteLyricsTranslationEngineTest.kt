/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.util.NvidiaAiKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RemoteLyricsTranslationEngineTest {

    @Before
    fun setUp() {
        PreferenceUtil.lyricsCloudTranslationEnabled = false
    }

    @After
    fun tearDown() {
        PreferenceUtil.lyricsCloudTranslationEnabled = false
    }

    @Test
    fun sinConsentimientoDevuelveOriginalSinLlamarALaRed() {
        val engine = RemoteLyricsTranslationEngine(
            NvidiaAiKeyProvider(RuntimeEnvironment.getApplication())
        )
        val original = "Hello\nWorld"

        val result = engine.translate(original, "es")

        assertEquals(original, result)
        assertTrue(engine.lastError.orEmpty().contains("consentimiento"))
    }
}
