package code.name.monkey.retromusic.lyrics.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomanizationHelperTest {

    @Test
    fun `analyzeScript detects Japanese hiragana`() {
        val result = RomanizationHelper.analyzeScript("こんにちは")
        assertTrue(result.hasJapanese)
        assertEquals("ja", result.dominantScript)
        assertFalse(result.isPurelyLatin)
    }

    @Test
    fun `analyzeScript detects Japanese katakana`() {
        val result = RomanizationHelper.analyzeScript("カタカナ")
        assertTrue(result.hasJapanese)
        assertEquals("ja", result.dominantScript)
    }

    @Test
    fun `analyzeScript detects Chinese hanzi`() {
        val result = RomanizationHelper.analyzeScript("你好")
        assertTrue(result.hasChinese)
        assertEquals("zh", result.dominantScript)
    }

    @Test
    fun `analyzeScript detects Korean hangul`() {
        val result = RomanizationHelper.analyzeScript("안녕하세요")
        assertTrue(result.hasKorean)
        assertEquals("ko", result.dominantScript)
    }

    @Test
    fun `analyzeScript detects Cyrillic`() {
        val result = RomanizationHelper.analyzeScript("Привет")
        assertTrue(result.hasCyrillic)
        assertEquals("ru", result.dominantScript)
    }

    @Test
    fun `analyzeScript detects Arabic`() {
        val result = RomanizationHelper.analyzeScript("مرحبا")
        assertTrue(result.hasArabic)
        assertEquals("ar", result.dominantScript)
    }

    @Test
    fun `analyzeScript detects Greek`() {
        val result = RomanizationHelper.analyzeScript("Γειά σου")
        assertTrue(result.hasGreek)
        assertEquals("el", result.dominantScript)
    }

    @Test
    fun `analyzeScript detects Hebrew`() {
        val result = RomanizationHelper.analyzeScript("שלום")
        assertTrue(result.hasHebrew)
        assertEquals("he", result.dominantScript)
    }

    @Test
    fun `analyzeScript detects pure Latin`() {
        val result = RomanizationHelper.analyzeScript("Hello World")
        assertTrue(result.isPurelyLatin)
        assertEquals("la", result.dominantScript)
        assertFalse(result.hasJapanese)
        assertFalse(result.hasKorean)
        assertFalse(result.hasChinese)
    }

    @Test
    fun `analyzeScript handles blank text`() {
        val result = RomanizationHelper.analyzeScript("")
        assertTrue(result.isPurelyLatin)
        assertEquals("la", result.dominantScript)
    }

    @Test
    fun `analyzeScript handles null text`() {
        val result = RomanizationHelper.analyzeScript(null)
        assertTrue(result.isPurelyLatin)
    }

    @Test
    fun `needsRomanization returns true for Japanese`() {
        assertTrue(RomanizationHelper.needsRomanization("こんにちは"))
    }

    @Test
    fun `needsRomanization returns true for Korean`() {
        assertTrue(RomanizationHelper.needsRomanization("안녕하세요"))
    }

    @Test
    fun `needsRomanization returns true for Chinese`() {
        assertTrue(RomanizationHelper.needsRomanization("你好"))
    }

    @Test
    fun `needsRomanization returns false for Latin`() {
        assertFalse(RomanizationHelper.needsRomanization("Hello World"))
    }

    @Test
    fun `needsRomanization returns false for blank`() {
        assertFalse(RomanizationHelper.needsRomanization(""))
        assertFalse(RomanizationHelper.needsRomanization(null))
    }

    @Test
    fun `formatForDisplay combines original and romanized`() {
        val result = RomanizationHelper.formatForDisplay("こんにちは", "Konnichiwa")
        assertEquals("こんにちは  |  Konnichiwa", result)
    }

    @Test
    fun `formatForDisplay returns original when no romanized`() {
        val result = RomanizationHelper.formatForDisplay("Hello", null)
        assertEquals("Hello", result)
    }

    @Test
    fun `formatForDisplay returns romanized when no original`() {
        val result = RomanizationHelper.formatForDisplay(null, "Konnichiwa")
        assertEquals("Konnichiwa", result)
    }

    @Test
    fun `formatForDisplay returns single when identical`() {
        val result = RomanizationHelper.formatForDisplay("Hello", "Hello")
        assertEquals("Hello", result)
    }

    @Test
    fun `formatForDisplay uses custom separator`() {
        val result = RomanizationHelper.formatForDisplay("こんにちは", "Konnichiwa", " / ")
        assertEquals("こんにちは / Konnichiwa", result)
    }

    @Test
    fun `extractRomanized extracts second part`() {
        val result = RomanizationHelper.extractRomanized("こんにちは  |  Konnichiwa")
        assertEquals("Konnichiwa", result)
    }

    @Test
    fun `extractRomanized returns null when no separator`() {
        val result = RomanizationHelper.extractRomanized("Hello")
        assertNull(result)
    }

    @Test
    fun `detectLanguage returns ja for Japanese`() {
        assertEquals("ja", RomanizationHelper.detectLanguage("こんにちは"))
    }

    @Test
    fun `detectLanguage returns ko for Korean`() {
        assertEquals("ko", RomanizationHelper.detectLanguage("안녕하세요"))
    }

    @Test
    fun `detectLanguage returns zh for Chinese`() {
        assertEquals("zh", RomanizationHelper.detectLanguage("你好"))
    }

    @Test
    fun `detectLanguage returns empty for Latin`() {
        assertEquals("", RomanizationHelper.detectLanguage("Hello World"))
    }

    @Test
    fun `isValidRomanization returns true for similar length`() {
        assertTrue(RomanizationHelper.isValidRomanization("こんにちは", "Konnichiwa"))
    }

    @Test
    fun `isValidRomanization returns false for very different length`() {
        assertFalse(RomanizationHelper.isValidRomanization("こんにちは", "a"))
    }

    @Test
    fun `isValidRomanization returns true for identical`() {
        assertTrue(RomanizationHelper.isValidRomanization("Hello", "Hello"))
    }

    @Test
    fun `isValidRomanization returns false for blank`() {
        assertFalse(RomanizationHelper.isValidRomanization("", "test"))
        assertFalse(RomanizationHelper.isValidRomanization("test", ""))
        assertFalse(RomanizationHelper.isValidRomanization(null, "test"))
    }

    @Test
    fun `mergePlain combines timestamped romanized lines`() {
        val result = RomanizationHelper.mergePlain(
            "こんにちは\n\n世界",
            "[00:01.00]Konnichiwa\n[00:02.00]Sekai"
        )

        assertEquals("こんにちは  |  Konnichiwa\n\n世界  |  Sekai", result)
    }

    @Test
    fun `mergePlain returns original when line counts differ`() {
        val original = "こんにちは\n世界"
        assertEquals(original, RomanizationHelper.mergePlain(original, "Konnichiwa"))
    }

    @Test
    fun `mergePlain leaves Latin text unchanged`() {
        assertEquals("Hello", RomanizationHelper.mergePlain("Hello", "Hello"))
    }
}
