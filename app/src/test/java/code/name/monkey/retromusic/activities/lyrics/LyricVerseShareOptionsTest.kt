package code.name.monkey.retromusic.activities.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricVerseShareOptionsTest {
    @Test
    fun `keeps current verse first and removes blank duplicates`() {
        assertEquals(
            listOf("Primer verso", "Segundo verso", "Tercer verso"),
            LyricVerseShareOptions.verses(
                " Primer verso ",
                listOf("Segundo verso", "", "Primer verso", "Tercer verso")
            )
        )
    }

    @Test
    fun `offers multiple visual options`() {
        assertEquals(4, LyricVerseShareOptions.styles.size)
        assertEquals(4, LyricVerseShareOptions.themes.size)
        assertEquals(4, LyricVerseShareOptions.colors.size)
    }
}
