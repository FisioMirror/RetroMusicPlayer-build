package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTagFeatureParserTest {
    @Test
    fun parsesBpmKeyAndReplayGain() {
        val features = AudioTagFeatureParser.parse(
            bpmValue = "128",
            keyValue = "C#m",
            trackGain = "-7.25 dB",
            r128TrackGain = null,
            genreValue = "Electronic",
            title = "Night Drive"
        )

        assertEquals(128, features.bpm)
        assertEquals("C#m", features.key)
        assertEquals(-7.25f, features.loudness, 0.001f)
        assertEquals("Electronic", features.genre)
        assertTrue(features.energy > 0.5f)
    }

    @Test
    fun unavailableLoudnessFallsBackToSentinelAndGenreFeedsMood() {
        val features = AudioTagFeatureParser.parse(
            bpmValue = "abc",
            keyValue = "Hm9",
            trackGain = "n/a",
            r128TrackGain = "n/a",
            genreValue = "Rock",
            title = "Happy dance party"
        )

        assertEquals(-1, features.bpm)
        assertEquals("", features.key)
        assertEquals(-999f, features.loudness, 0.001f)
        assertEquals("Rock", features.genre)
        assertEquals("happy", features.mood)
        assertEquals(0.5f, features.energy, 0.001f)
    }

    @Test
    fun r128NegativeValuesAreConvertedToDecibels() {
        val features = AudioTagFeatureParser.parse(
            bpmValue = null,
            keyValue = null,
            trackGain = null,
            r128TrackGain = "-256",
            genreValue = "",
            title = "Song"
        )

        assertEquals(-1f, features.loudness, 0.001f)
        assertEquals("", features.genre)
        assertEquals("unknown", features.mood)
    }

    @Test
    fun embeddedLyricsContributeToMood() {
        val features = AudioTagFeatureParser.parse(
            bpmValue = null,
            keyValue = null,
            trackGain = null,
            r128TrackGain = null,
            genreValue = "Pop",
            title = "Happy dance party",
            lyricsValue = "lloro solo soledad adiós tristeza"
        )

        assertEquals("sad", features.mood)
    }

    @Test
    fun rejectsInvalidBpmAndUsesR128WhenReplayGainIsAbsent() {
        val features = AudioTagFeatureParser.parse(
            bpmValue = "999",
            keyValue = null,
            trackGain = null,
            r128TrackGain = "256",
            genreValue = null,
            title = "Acoustic song"
        )

        assertEquals(-1, features.bpm)
        assertEquals(1f, features.loudness, 0.001f)
        assertEquals(0.25f, features.energy, 0.001f)
    }
}
