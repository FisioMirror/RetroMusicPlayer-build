/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoodConfidenceTest {

    @Test
    fun analyzePrefiereLaSenalDelTextoYAsignaConfianza() {
        val signal = MoodConfidence.analyze("happy dance party", "rock")

        assertEquals(DjIaEngine.Mood.HAPPY, signal.mood)
        assertEquals(0.51f, signal.confidence, 0.001f)
    }

    @Test
    fun analyzeUsaGeneroCuandoElTextoNoResuelve() {
        val signal = MoodConfidence.analyze("sin senales", " Rock ")

        assertEquals(DjIaEngine.Mood.ENERGETIC, signal.mood)
        assertEquals(0.65f, signal.confidence, 0.001f)
    }

    @Test
    fun analyzeDevuelveUnknownSinSenales() {
        val signal = MoodConfidence.analyze(null, null)

        assertEquals(DjIaEngine.Mood.UNKNOWN, signal.mood)
        assertEquals(0f, signal.confidence, 0.001f)
    }

    @Test
    fun fromStoredNormalizaYValidaElValorGuardado() {
        val signal = MoodConfidence.fromStored("happy", 0.4f)

        assertEquals(DjIaEngine.Mood.HAPPY, signal?.mood)
        assertEquals(0.4f, signal?.confidence ?: 0f, 0.001f)
        assertEquals(1f, MoodConfidence.fromStored("HAPPY", 2f)?.confidence ?: 0f, 0.001f)
        assertNull(MoodConfidence.fromStored("", 0.5f))
        assertNull(MoodConfidence.fromStored("happy", 0f))
        assertNull(MoodConfidence.fromStored("not-a-mood", 0.5f))
    }
}
