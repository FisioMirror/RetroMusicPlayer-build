package code.name.monkey.retromusic.service.djia

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayPartMixPlannerTest {

    @Test
    fun hourBoundariesMapToDayParts() {
        assertEquals(DayPart.MADRUGADA, DayPartMixPlanner.forHour(0).dayPart)
        assertEquals(DayPart.MADRUGADA, DayPartMixPlanner.forHour(5).dayPart)
        assertEquals(DayPart.MANANA, DayPartMixPlanner.forHour(6).dayPart)
        assertEquals(DayPart.MANANA, DayPartMixPlanner.forHour(11).dayPart)
        assertEquals(DayPart.TARDE, DayPartMixPlanner.forHour(12).dayPart)
        assertEquals(DayPart.TARDE, DayPartMixPlanner.forHour(17).dayPart)
        assertEquals(DayPart.NOCHE, DayPartMixPlanner.forHour(18).dayPart)
        assertEquals(DayPart.NOCHE, DayPartMixPlanner.forHour(23).dayPart)
    }

    @Test
    fun outOfRangeHoursAreNormalized() {
        assertEquals(0, DayPartMixPlanner.normalizeHour(24))
        assertEquals(23, DayPartMixPlanner.normalizeHour(-1))
        assertEquals(DayPart.MADRUGADA, DayPartMixPlanner.forHour(24).dayPart)
        assertEquals(DayPart.NOCHE, DayPartMixPlanner.forHour(-1).dayPart)
        assertEquals(DayPart.MANANA, DayPartMixPlanner.forHour(30).dayPart)
    }

    @Test
    fun madrugadaSuggestsCalmWithDeepCuts() {
        val suggestion = DayPartMixPlanner.forDayPart(DayPart.MADRUGADA)
        assertEquals(DjIaEngine.Mood.CALM, suggestion.mood)
        assertEquals(0.30f, suggestion.targetEnergy, 0.001f)
        assertTrue(suggestion.deepCuts)
        assertFalse(suggestion.throwbacks)
    }

    @Test
    fun tardeSuggestsEnergetic() {
        val suggestion = DayPartMixPlanner.forDayPart(DayPart.TARDE)
        assertEquals(DjIaEngine.Mood.ENERGETIC, suggestion.mood)
        assertEquals(0.80f, suggestion.targetEnergy, 0.001f)
        assertFalse(suggestion.deepCuts)
        assertFalse(suggestion.throwbacks)
    }

    @Test
    fun nocheSuggestsThrowbacks() {
        val suggestion = DayPartMixPlanner.forDayPart(DayPart.NOCHE)
        assertTrue(suggestion.throwbacks)
        assertFalse(suggestion.deepCuts)
    }

    @Test
    fun allSuggestionsHaveValidValues() {
        for (part in DayPart.entries) {
            val suggestion = DayPartMixPlanner.forDayPart(part)
            assertEquals(part, suggestion.dayPart)
            assertTrue(suggestion.targetEnergy in 0f..1f)
            assertTrue(suggestion.minBpm > 0)
            assertTrue(suggestion.maxBpm > suggestion.minBpm)
            assertTrue(suggestion.mood != DjIaEngine.Mood.UNKNOWN)
        }
    }

    @Test
    fun applyPreservesDurationAndFilters() {
        val base = DjIaEngine.MixRules(
            targetMood = DjIaEngine.Mood.ROMANTIC,
            targetEnergy = 0.4f,
            maxMinutes = 60,
            avoidSameArtist = false,
            avoidSameAlbum = false,
            targetGenre = "rock",
            targetDecade = 1990,
            targetLanguage = "es",
            minBpm = 50,
            maxBpm = 70
        )
        val applied = DayPartMixPlanner.apply(base, DayPart.TARDE)

        assertEquals(60, applied.maxMinutes)
        assertEquals("rock", applied.targetGenre)
        assertEquals(1990, applied.targetDecade)
        assertEquals("es", applied.targetLanguage)
        assertFalse(applied.avoidSameArtist)
        assertFalse(applied.avoidSameAlbum)
        assertEquals(DjIaEngine.Mood.ENERGETIC, applied.targetMood)
        assertEquals(0.80f, applied.targetEnergy, 0.001f)
        assertEquals(110, applied.minBpm)
        assertEquals(170, applied.maxBpm)
    }

    @Test
    fun applyNeverTurnsOffUserDeepCutsOrThrowbacks() {
        val userFlags = DjIaEngine.MixRules(deepCuts = true, throwbacks = true)
        val morning = DayPartMixPlanner.apply(userFlags, DayPart.MANANA)
        assertTrue(morning.deepCuts)
        assertTrue(morning.throwbacks)

        val plain = DjIaEngine.MixRules()
        val night = DayPartMixPlanner.apply(plain, DayPart.MADRUGADA)
        assertTrue(night.deepCuts)
        assertFalse(night.throwbacks)
    }

    @Test
    fun hourOfUsesTimeZone() {
        // 1970-01-01T03:00:00Z → 03 h en UTC y 08 h en GMT+5.
        val instant = 3L * 60L * 60L * 1000L
        assertEquals(3, DayPartMixPlanner.hourOf(instant, TimeZone.getTimeZone("UTC")))
        assertEquals(8, DayPartMixPlanner.hourOf(instant, TimeZone.getTimeZone("GMT+05:00")))
    }

    @Test
    fun applyAtPicksDayPartFromInstantAndZone() {
        val instant = 3L * 60L * 60L * 1000L
        val base = DjIaEngine.MixRules(maxMinutes = 30)

        val utcApplied = DayPartMixPlanner.applyAt(base, instant, TimeZone.getTimeZone("UTC"))
        assertEquals(DjIaEngine.Mood.CALM, utcApplied.targetMood)
        assertEquals(30, utcApplied.maxMinutes)

        val plusFive = DayPartMixPlanner.applyAt(base, instant, TimeZone.getTimeZone("GMT+05:00"))
        assertEquals(DjIaEngine.Mood.HAPPY, plusFive.targetMood)
        assertEquals(90, plusFive.minBpm)
        assertEquals(140, plusFive.maxBpm)
    }

    @Test
    fun forNowMatchesForHour() {
        val instant = 3L * 60L * 60L * 1000L
        val utc = TimeZone.getTimeZone("UTC")
        assertEquals(
            DayPartMixPlanner.forHour(3),
            DayPartMixPlanner.forNow(instant, utc)
        )
    }

    @Test
    fun suggestionsAreDeterministic() {
        assertEquals(
            DayPartMixPlanner.forDayPart(DayPart.NOCHE),
            DayPartMixPlanner.forDayPart(DayPart.NOCHE)
        )
    }
}
