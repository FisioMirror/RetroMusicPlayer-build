package code.name.monkey.retromusic.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcOffsetAdjusterTest {

    @Test
    fun `applyOffset positive shifts timestamps forward`() {
        val lrc = "[00:01.00]Hello\n[00:05.00]World"
        val result = LrcOffsetAdjuster.applyOffset(lrc, 2000)
        assertTrue(result.contains("[00:03.00]Hello"))
        assertTrue(result.contains("[00:07.00]World"))
    }

    @Test
    fun `applyOffset negative shifts timestamps backward`() {
        val lrc = "[00:05.00]Hello\n[00:10.00]World"
        val result = LrcOffsetAdjuster.applyOffset(lrc, -2000)
        assertTrue(result.contains("[00:03.00]Hello"))
        assertTrue(result.contains("[00:08.00]World"))
    }

    @Test
    fun `applyOffset clamps at zero`() {
        val lrc = "[00:01.00]Hello"
        val result = LrcOffsetAdjuster.applyOffset(lrc, -5000)
        assertTrue(result.contains("[00:00.00]Hello"))
    }

    @Test
    fun `applyOffset zero returns original`() {
        val lrc = "[00:01.00]Hello"
        assertEquals(lrc, LrcOffsetAdjuster.applyOffset(lrc, 0))
    }

    @Test
    fun `applyOffset blank returns blank`() {
        assertEquals("", LrcOffsetAdjuster.applyOffset("", 1000))
        assertEquals("", LrcOffsetAdjuster.applyOffset(null, 1000))
    }

    @Test
    fun `applyOffset preserves metadata lines`() {
        val lrc = "[ti:Song]\n[ar:Artist]\n[00:01.00]Hello"
        val result = LrcOffsetAdjuster.applyOffset(lrc, 1000)
        assertTrue(result.contains("[ti:Song]"))
        assertTrue(result.contains("[ar:Artist]"))
        assertTrue(result.contains("[00:02.00]Hello"))
    }

    @Test
    fun `applyOffset updates existing offset tag`() {
        val lrc = "[offset:+500]\n[00:01.00]Hello"
        val result = LrcOffsetAdjuster.applyOffset(lrc, 1000)
        assertTrue(result.contains("[offset:1500]"))
        assertTrue(result.contains("[00:02.00]Hello"))
    }

    @Test
    fun `applyOffset shifts word-level timestamps in enhanced LRC`() {
        val lrc = "[00:01.00]<00:01.00>Hel<00:01.50>lo"
        val result = LrcOffsetAdjuster.applyOffset(lrc, 1000)
        assertTrue(result.contains("[00:02.00]"))
        assertTrue(result.contains("<00:02.00>"))
        assertTrue(result.contains("<00:02.50>"))
    }

    @Test
    fun `computeOffsetForSync returns difference`() {
        assertEquals(2000L, LrcOffsetAdjuster.computeOffsetForSync(1000, 3000))
        assertEquals(-1000L, LrcOffsetAdjuster.computeOffsetForSync(5000, 4000))
        assertEquals(0L, LrcOffsetAdjuster.computeOffsetForSync(3000, 3000))
    }

    @Test
    fun `findActiveLineTimestamp returns correct line`() {
        val lrc = "[00:01.00]Line1\n[00:05.00]Line2\n[00:10.00]Line3"
        assertEquals(1000L, LrcOffsetAdjuster.findActiveLineTimestamp(lrc, 2000))
        assertEquals(5000L, LrcOffsetAdjuster.findActiveLineTimestamp(lrc, 7000))
        assertEquals(10000L, LrcOffsetAdjuster.findActiveLineTimestamp(lrc, 15000))
    }

    @Test
    fun `findActiveLineTimestamp returns null before first line`() {
        val lrc = "[00:05.00]Line1\n[00:10.00]Line2"
        assertNull(LrcOffsetAdjuster.findActiveLineTimestamp(lrc, 2000))
    }

    @Test
    fun `findActiveLineTimestamp blank returns null`() {
        assertNull(LrcOffsetAdjuster.findActiveLineTimestamp("", 1000))
        assertNull(LrcOffsetAdjuster.findActiveLineTimestamp(null, 1000))
    }

    @Test
    fun `applyOffset handles multiple timestamps per line`() {
        val lrc = "[00:01.00][00:02.00]Repeated"
        val result = LrcOffsetAdjuster.applyOffset(lrc, 1000)
        assertTrue(result.contains("[00:02.00][00:03.00]Repeated"))
    }

    @Test
    fun `applyOffset large positive offset`() {
        val lrc = "[00:01.00]Hello"
        val result = LrcOffsetAdjuster.applyOffset(lrc, 60_000)
        assertTrue(result.contains("[01:01.00]Hello"))
    }

    @Test
    fun `applyLineSync changes only selected line`() {
        val lrc = "[00:01.00]Hello\n[00:05.00]World"
        val result = LrcOffsetAdjuster.applyLineSync(lrc, 1, 7_000)
        assertTrue(result.contains("[00:01.00]Hello"))
        assertTrue(result.contains("[00:07.00]World"))
    }

    @Test
    fun `applyLineSync shifts words and preserves metadata`() {
        val lrc = "[ti:Song]\n[00:01.00]<00:01.00>Hel<00:01.50>lo"
        val result = LrcOffsetAdjuster.applyLineSync(lrc, 0, 3_000)
        assertTrue(result.contains("[ti:Song]"))
        assertTrue(result.contains("[00:03.00]"))
        assertTrue(result.contains("<00:03.00>"))
        assertTrue(result.contains("<00:03.50>"))
    }

    @Test
    fun `applyLineSync rejects invalid index and clamps negative target`() {
        val lrc = "[00:01.00]Hello"
        assertEquals(lrc, LrcOffsetAdjuster.applyLineSync(lrc, 4, 3_000))
        assertTrue(LrcOffsetAdjuster.applyLineSync(lrc, 0, -1).contains("[00:00.00]Hello"))
    }
}
