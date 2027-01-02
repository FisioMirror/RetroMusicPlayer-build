package code.name.monkey.retromusic.lyrics.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LyricsTranslatorTest {

    @Before
    fun setup() {
        LyricsTranslator.clearCache()
    }

    @Test
    fun `translateLrc preserves timestamps with passthrough`() {
        val lrc = "[00:01.00]Hello world\n[00:05.00]How are you\n[00:10.00]Goodbye"
        val result = LyricsTranslator.translateLrc(lrc, "es")
        assertEquals(lrc, result)
    }

    @Test
    fun `translateLrc with custom engine translates text preserves timestamps`() {
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String =
                text.lines().joinToString("\n") { "TR:${it}" }
            override val id: String = "test-upper"
        }
        val lrc = "[00:01.00]Hello\n[00:05.00]World"
        val result = LyricsTranslator.translateLrc(lrc, "es", engine)
        assertTrue(result.contains("[00:01.00]TR:Hello"))
        assertTrue(result.contains("[00:05.00]TR:World"))
    }

    @Test
    fun `translateLrc handles blank input`() {
        assertEquals("", LyricsTranslator.translateLrc("", "es"))
        assertEquals("   ", LyricsTranslator.translateLrc("   ", "es"))
    }

    @Test
    fun `translateLrc handles blank target lang`() {
        val lrc = "[00:01.00]Hello"
        assertEquals(lrc, LyricsTranslator.translateLrc(lrc, ""))
    }

    @Test
    fun `translateLrc handles lines without timestamps`() {
        val lrc = "No timestamp line\n[00:05.00]Has timestamp"
        val result = LyricsTranslator.translateLrc(lrc, "es")
        assertTrue(result.contains("No timestamp line"))
        assertTrue(result.contains("[00:05.00]Has timestamp"))
    }

    @Test
    fun `translatePlain preserves line count with passthrough`() {
        val plain = "Line one\nLine two\nLine three"
        val result = LyricsTranslator.translatePlain(plain, "es")
        assertEquals(plain, result)
    }

    @Test
    fun `translatePlain with custom engine`() {
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String =
                text.lines().joinToString("\n") { "ES:${it}" }
            override val id: String = "test-es"
        }
        val plain = "Hello\nWorld"
        val result = LyricsTranslator.translatePlain(plain, "es", engine)
        assertEquals("ES:Hello\nES:World", result)
    }

    @Test
    fun `translatePlain handles blank lines`() {
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String =
                text.lines().joinToString("\n") { "T:${it}" }
            override val id: String = "test-blank"
        }
        val plain = "Line1\n\nLine2"
        val result = LyricsTranslator.translatePlain(plain, "es", engine)
        assertTrue(result.contains("T:Line1"))
        assertTrue(result.contains("T:Line2"))
        // Blank line should be preserved
        assertTrue(result.contains("\n\n") || result.lines().size == 3)
    }

    @Test
    fun `cache returns same result on repeated calls`() {
        var callCount = 0
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String {
                callCount++
                return "translated"
            }
            override val id: String = "test-cache"
        }
        val lrc = "[00:01.00]Hello"
        val result1 = LyricsTranslator.translateLrc(lrc, "es", engine)
        val result2 = LyricsTranslator.translateLrc(lrc, "es", engine)
        assertEquals(result1, result2)
        assertEquals(1, callCount) // engine should only be called once (cached)
    }

    @Test
    fun `clearCache forces re-translation`() {
        var callCount = 0
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String {
                callCount++
                return "translated-$callCount"
            }
            override val id: String = "test-clear"
        }
        val lrc = "[00:01.00]Hello"
        LyricsTranslator.translateLrc(lrc, "es", engine)
        LyricsTranslator.clearCache()
        LyricsTranslator.translateLrc(lrc, "es", engine)
        assertEquals(2, callCount)
    }

    @Test
    fun `different target langs produce different cache entries`() {
        var callCount = 0
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String {
                callCount++
                return "translated-to-$targetLang"
            }
            override val id: String = "test-lang"
        }
        val lrc = "[00:01.00]Hello"
        LyricsTranslator.translateLrc(lrc, "es", engine)
        LyricsTranslator.translateLrc(lrc, "fr", engine)
        assertEquals(2, callCount)
    }

    @Test
    fun `engine exception returns original`() {
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String =
                throw RuntimeException("Translation failed")
            override val id: String = "test-error"
        }
        val lrc = "[00:01.00]Hello"
        val result = LyricsTranslator.translateLrc(lrc, "es", engine)
        assertEquals(lrc, result)
    }

    @Test
    fun `engine errors are not cached`() {
        var callCount = 0
        val engine = object : LyricsTranslator.TranslatorEngine {
            override fun translate(text: String, targetLang: String): String {
                callCount++
                return text
            }
            override val id: String = "test-error-no-cache"
            override val lastError: String? = "error"
        }
        val lrc = "[00:01.00]Hello"

        assertEquals(lrc, LyricsTranslator.translateLrc(lrc, "es", engine))
        assertEquals(lrc, LyricsTranslator.translateLrc(lrc, "es", engine))
        assertEquals(2, callCount)
    }

    @Test
    fun `LRC with metadata tags is preserved`() {
        val lrc = "[ti:Song Title]\n[ar:Artist]\n[00:01.00]Hello world"
        val result = LyricsTranslator.translateLrc(lrc, "es")
        assertTrue(result.contains("[ti:Song Title]"))
        assertTrue(result.contains("[ar:Artist]"))
        assertTrue(result.contains("[00:01.00]Hello world"))
    }
}
