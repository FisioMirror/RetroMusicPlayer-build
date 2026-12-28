package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LlmPackManagerTest {

    @Test
    fun `contentRangeStart parses standard header`() {
        assertEquals(1048576L, LlmPackManager.contentRangeStart("bytes 1048576-2097151/2097152"))
    }

    @Test
    fun `contentRangeTotal parses standard header`() {
        assertEquals(2097152L, LlmPackManager.contentRangeTotal("bytes 1048576-2097151/2097152"))
    }

    @Test
    fun `contentRangeTotal returns null for unknown total`() {
        assertEquals(0L, LlmPackManager.contentRangeStart("bytes 0-0/*"))
        assertNull(LlmPackManager.contentRangeTotal("bytes 0-0/*"))
    }

    @Test
    fun `contentRange parsers reject invalid headers`() {
        assertNull(LlmPackManager.contentRangeStart(null))
        assertNull(LlmPackManager.contentRangeStart("items 0-1/2"))
        assertNull(LlmPackManager.contentRangeTotal("bytes abc-def/ghi"))
        assertNull(LlmPackManager.contentRangeStart("bytes -5/10"))
    }
}
