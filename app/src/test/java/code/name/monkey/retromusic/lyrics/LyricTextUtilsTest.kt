package code.name.monkey.retromusic.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricTextUtilsTest {

    private val lines = listOf(
        TimedLine(startMs = 1_000L, text = "Primero"),
        TimedLine(startMs = 5_000L, text = "Segundo"),
        TimedLine(startMs = 9_000L, text = "Tercero")
    )

    @Test
    fun `currentLine returns first line before playback starts`() {
        assertEquals(lines.first(), LyricTextUtils.currentLine(lines, 0L))
    }

    @Test
    fun `currentLine returns latest line at or before progress`() {
        assertEquals(lines[1], LyricTextUtils.currentLine(lines, 5_000L))
        assertEquals(lines[1], LyricTextUtils.currentLine(lines, 8_999L))
        assertEquals(lines[2], LyricTextUtils.currentLine(lines, 12_000L))
    }

    @Test
    fun `currentLine returns null for empty lyrics`() {
        assertNull(LyricTextUtils.currentLine(emptyList(), 1_000L))
    }

    @Test
    fun `plainText removes timestamps and preserves line order`() {
        assertEquals("Primero\nSegundo\nTercero", LyricTextUtils.plainText(lines))
    }
}
