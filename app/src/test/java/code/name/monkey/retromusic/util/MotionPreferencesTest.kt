package code.name.monkey.retromusic.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionPreferencesTest {
    @Test
    fun `duracion se detiene cuando el sistema desactiva animaciones`() {
        assertEquals(0L, MotionPreferences.durationForAnimatorScale(1_000L, 0f))
        assertEquals(0L, MotionPreferences.durationForAnimatorScale(1_000L, -1f))
    }

    @Test
    fun `duracion respeta la escala del sistema`() {
        assertEquals(1_000L, MotionPreferences.durationForAnimatorScale(1_000L, 1f))
        assertEquals(500L, MotionPreferences.durationForAnimatorScale(1_000L, 2f))
        assertEquals(0L, MotionPreferences.durationForAnimatorScale(0L, 1f))
    }
}
