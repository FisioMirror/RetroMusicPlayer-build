package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjFreeTextParserTest {

    @Test
    fun `parse duration in hours`() {
        val result = DjFreeTextParser.parse("una hora para estudiar")
        assertNotNull(result)
        assertEquals(60, result!!.rules.maxMinutes)
        assertTrue(result.appliedFields.any { it.contains("duración") })
    }

    @Test
    fun `parse duration in minutes`() {
        val result = DjFreeTextParser.parse("30 minutos de música tranquila")
        assertNotNull(result)
        assertEquals(30, result!!.rules.maxMinutes)
    }

    @Test
    fun `parse duration numeric hours`() {
        val result = DjFreeTextParser.parse("2 horas de rock")
        assertNotNull(result)
        assertEquals(120, result!!.rules.maxMinutes)
    }

    @Test
    fun `parse duration media hora`() {
        val result = DjFreeTextParser.parse("media hora para relajarme")
        assertNotNull(result)
        assertEquals(30, result!!.rules.maxMinutes)
    }

    @Test
    fun `parse mood calm`() {
        val result = DjFreeTextParser.parse("música tranquila por 30 minutos")
        assertNotNull(result)
        assertEquals(DjIaEngine.Mood.CALM, result!!.rules.targetMood)
        assertEquals(0.2f, result.rules.targetEnergy, 0.01f)
    }

    @Test
    fun `parse mood energetic`() {
        val result = DjFreeTextParser.parse("música intensa y enérgica")
        assertNotNull(result)
        assertEquals(DjIaEngine.Mood.ENERGETIC, result!!.rules.targetMood)
    }

    @Test
    fun `parse study mode`() {
        val result = DjFreeTextParser.parse("una hora para estudiar")
        assertNotNull(result)
        assertEquals(DjIaEngine.Mood.CALM, result!!.rules.targetMood)
        assertEquals(0.15f, result.rules.targetEnergy, 0.01f)
        assertEquals(60, result.rules.maxMinutes)
    }

    @Test
    fun `parse genre rock`() {
        val result = DjFreeTextParser.parse("rock de los 80")
        assertNotNull(result)
        assertEquals("Rock", result!!.rules.targetGenre)
    }

    @Test
    fun `parse decade 80s`() {
        val result = DjFreeTextParser.parse("música de los 80")
        assertNotNull(result)
        assertEquals(1980, result!!.rules.targetDecade)
        assertTrue(result.rules.throwbacks)
    }

    @Test
    fun `parse decade 90s shortcut`() {
        val result = DjFreeTextParser.parse("hits de 90s")
        assertNotNull(result)
        assertEquals(1990, result!!.rules.targetDecade)
    }

    @Test
    fun `parse bpm range`() {
        val result = DjFreeTextParser.parse("rock con bpm de 100 a 120")
        assertNotNull(result)
        assertEquals(100, result!!.rules.minBpm)
        assertEquals(120, result.rules.maxBpm)
    }

    @Test
    fun `parse bpm single`() {
        val result = DjFreeTextParser.parse("música con bpm 128")
        assertNotNull(result)
        assertEquals(118, result!!.rules.minBpm)
        assertEquals(138, result.rules.maxBpm)
    }

    @Test
    fun `parse language spanish`() {
        val result = DjFreeTextParser.parse("música en español")
        assertNotNull(result)
        assertEquals("es", result!!.rules.targetLanguage)
    }

    @Test
    fun `parse language english`() {
        val result = DjFreeTextParser.parse("songs in english")
        assertNotNull(result)
        assertEquals("en", result!!.rules.targetLanguage)
    }

    @Test
    fun `parse combined request`() {
        val result = DjFreeTextParser.parse("una hora de rock de los 80 con bpm 100 a 120")
        assertNotNull(result)
        assertEquals(60, result!!.rules.maxMinutes)
        assertEquals("Rock", result.rules.targetGenre)
        assertEquals(1980, result.rules.targetDecade)
        assertEquals(100, result.rules.minBpm)
        assertEquals(120, result.rules.maxBpm)
        assertTrue(result.appliedFields.size >= 4)
    }

    @Test
    fun `parse returns null for unrecognizable text`() {
        assertNull(DjFreeTextParser.parse("asdfghjkl"))
        assertNull(DjFreeTextParser.parse(""))
        assertNull(DjFreeTextParser.parse("   "))
    }

    @Test
    fun `parse does not match voice commands`() {
        // "pausa" es un comando de voz, no un request libre
        val result = DjFreeTextParser.parse("pausa")
        assertNull(result)
    }

    @Test
    fun `parse romanian accent normalization`() {
        val result = DjFreeTextParser.parse("música acústica y relajada")
        assertNotNull(result)
        assertEquals(DjIaEngine.Mood.CALM, result!!.rules.targetMood)
    }

    @Test
    fun `parse summary is readable`() {
        val result = DjFreeTextParser.parse("30 minutos de jazz")
        assertNotNull(result)
        assertTrue(result!!.summary.contains("30"))
        assertTrue(result.summary.contains("Jazz"))
    }

    @Test
    fun `parse bpm range with dash punctuation`() {
        for (text in listOf("rock con bpm 100-120", "rock con bpm 100–120")) {
            val result = DjFreeTextParser.parse(text)
            assertNotNull(result)
            assertEquals(100, result!!.rules.minBpm)
            assertEquals(120, result.rules.maxBpm)
        }
    }

    @Test
    fun `parse accented genre and language keywords`() {
        val genre = DjFreeTextParser.parse("música electrónica")
        assertNotNull(genre)
        assertEquals("Electronic", genre!!.rules.targetGenre)

        val language = DjFreeTextParser.parse("música en japonés")
        assertNotNull(language)
        assertEquals("ja", language!!.rules.targetLanguage)
    }
}
