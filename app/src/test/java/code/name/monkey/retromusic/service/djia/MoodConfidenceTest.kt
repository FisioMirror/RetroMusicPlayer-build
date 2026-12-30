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
    fun laLetraRealMandaSobreElTituloCuandoDiscrepan() {
        val signal = MoodConfidence.analyze(
            title = "happy dance party",
            genre = "rock",
            lyrics = "sad tears alone goodbye"
        )

        assertEquals(DjIaEngine.Mood.SAD, signal.mood)
        // 0.55 + 4 palabras * 0.015 = 0.61
        assertEquals(0.61f, signal.confidence, 0.001f)
    }

    @Test
    fun letraYTituloCoincidentesSumanConfianza() {
        val signal = MoodConfidence.analyze(
            title = "happy smile",
            genre = null,
            lyrics = "happy smile dance sun"
        )

        assertEquals(DjIaEngine.Mood.HAPPY, signal.mood)
        // max(0.55 + 4*0.015, 0.45 + 2*0.02) + 0.06 = 0.67
        assertEquals(0.67f, signal.confidence, 0.001f)
    }

    @Test
    fun audioEnergeticoResuelveCuandoNoHayTextoNiGenero() {
        val signal = MoodConfidence.analyze(
            title = "sin senales",
            genre = null,
            audio = MoodConfidence.AudioSignals(energy = 0.95f, bpm = 140, loudness = -4f)
        )

        assertEquals(DjIaEngine.Mood.ENERGETIC, signal.mood)
        // 0.52 + 0.9*0.20 + 0.04 = 0.74
        assertEquals(0.74f, signal.confidence, 0.001f)
    }

    @Test
    fun audioCalmoResuelvePorBajoBpmYEnergia() {
        val signal = MoodConfidence.analyze(
            title = null,
            genre = null,
            audio = MoodConfidence.AudioSignals(energy = 0.10f, bpm = 60, loudness = -14f)
        )

        assertEquals(DjIaEngine.Mood.CALM, signal.mood)
        // 0.52 + 0.8*0.20 = 0.68
        assertEquals(0.68f, signal.confidence, 0.001f)
    }

    @Test
    fun generoYAudioCoincidentesRefuerzanLaConfianza() {
        val signal = MoodConfidence.analyze(
            title = "sin senales",
            genre = "rock",
            audio = MoodConfidence.AudioSignals(energy = 0.80f, bpm = 150, loudness = -999f)
        )

        assertEquals(DjIaEngine.Mood.ENERGETIC, signal.mood)
        // audio: 0.52 + 0.6*0.20 = 0.64; coincide con género 0.65 => 0.75
        assertEquals(0.75f, signal.confidence, 0.001f)
    }

    @Test
    fun audioMuyEnergeticoSuperaAlGeneroCalmo() {
        val signal = MoodConfidence.analyze(
            title = "sin senales",
            genre = "classical",
            audio = MoodConfidence.AudioSignals(energy = 1.0f, bpm = 160, loudness = -3f)
        )

        assertEquals(DjIaEngine.Mood.ENERGETIC, signal.mood)
        assertEquals(0.76f, signal.confidence, 0.001f)
    }

    @Test
    fun audioDebilNoPisaAlGeneroPeroBajaLaConfianza() {
        val signal = MoodConfidence.analyze(
            title = "sin senales",
            genre = "rock",
            audio = MoodConfidence.AudioSignals(energy = 0.28f, bpm = -1, loudness = -999f)
        )

        assertEquals(DjIaEngine.Mood.ENERGETIC, signal.mood)
        // audio calmo 0.608 < género 0.65 => discrepancia: género con 0.65 * 0.85
        assertEquals(0.5525f, signal.confidence, 0.001f)
    }

    @Test
    fun audioSinEnergiaValidaSeIgnora() {
        val signal = MoodConfidence.analyze(
            title = "sin senales",
            genre = "jazz",
            audio = MoodConfidence.AudioSignals(energy = Float.NaN)
        )

        assertEquals(DjIaEngine.Mood.ROMANTIC, signal.mood)
        assertEquals(0.65f, signal.confidence, 0.001f)
    }

    @Test
    fun fromFeatureDescartaEnergiaInvalidaYConservaValores() {
        assertNull(MoodConfidence.AudioSignals.fromFeature(null))
        val invalid = code.name.monkey.retromusic.db.DjAudioFeaturesEntity(
            songId = 1L,
            energy = Float.NaN,
            bpm = 120,
            loudness = -8f
        )
        assertNull(MoodConfidence.AudioSignals.fromFeature(invalid))
        val valid = code.name.monkey.retromusic.db.DjAudioFeaturesEntity(
            songId = 2L,
            energy = 0.7f,
            bpm = 128,
            loudness = -7f
        )
        val signals = MoodConfidence.AudioSignals.fromFeature(valid)
        assertEquals(0.7f, signals?.energy ?: 0f, 0.001f)
        assertEquals(128, signals?.bpm)
        assertEquals(-7f, signals?.loudness ?: 0f, 0.001f)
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
