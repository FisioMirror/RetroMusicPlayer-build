package code.name.monkey.retromusic.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleCleanerTest {
    @Test
    fun removesKnownTrailingAndBracketedNoise() {
        assertEquals(
            "Canción real",
            TitleCleaner.clean("Canción real (Official Video)")
        )
        assertEquals(
            "Canción real",
            TitleCleaner.clean("Canción real [320K]")
        )
        assertEquals(
            "Canción real",
            TitleCleaner.clean("Canción real HD")
        )
    }

    @Test
    fun preservesLegitimateParenthesesAndEmptyInput() {
        assertEquals("", TitleCleaner.clean(""))
        assertEquals(
            "Canción (en vivo)",
            TitleCleaner.clean("Canción (en vivo)")
        )
    }
}
