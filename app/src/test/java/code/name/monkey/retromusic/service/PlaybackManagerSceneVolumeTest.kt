package code.name.monkey.retromusic.service

import android.content.Context
import androidx.preference.PreferenceManager
import code.name.monkey.retromusic.CROSS_FADE_DURATION
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PlaybackManagerSceneVolumeTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private var manager: PlaybackManager? = null

    @After
    fun tearDown() {
        manager?.release()
        manager = null
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putInt(CROSS_FADE_DURATION, 0)
            .apply()
    }

    @Test
    fun factorDeEscenaSeReaplicaAlCambiarDePlayer() {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putInt(CROSS_FADE_DURATION, 1)
            .apply()
        val playbackManager = PlaybackManager(context).also { manager = it }

        playbackManager.setAmbientVolumeFactor(0.6f)
        assertEquals(
            0.6f,
            (playbackManager.playback as CrossFadePlayer).ambientVolumeFactor,
            0.001f
        )

        assertTrue(playbackManager.maybeSwitchToCrossFade(0))
        assertEquals(
            0.6f,
            (playbackManager.playback as RetroExoPlayer).ambientVolumeFactor,
            0.001f
        )

        assertTrue(playbackManager.maybeSwitchToCrossFade(1))
        assertEquals(
            0.6f,
            (playbackManager.playback as CrossFadePlayer).ambientVolumeFactor,
            0.001f
        )
    }
}
