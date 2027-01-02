package code.name.monkey.retromusic.activities.tageditor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Test

class BatchTagEditEvaluatorTest {

    @Test
    fun `prefilled values are not changes`() {
        val result = BatchTagEditEvaluator.evaluate(
            values = mapOf("title" to "Existing title", "artist" to "Existing artist"),
            initialValues = mapOf("title" to "Existing title", "artist" to "Existing artist"),
            clearFields = emptySet()
        )

        assertEquals(emptyMap<String, String>(), result.changes)
        assertNull(result.invalidField)
    }

    @Test
    fun `only edited fields are returned`() {
        val result = BatchTagEditEvaluator.evaluate(
            values = mapOf("title" to "New title", "artist" to "Existing artist"),
            initialValues = mapOf("title" to "Existing title", "artist" to "Existing artist"),
            clearFields = emptySet()
        )

        assertEquals(mapOf("title" to "New title"), result.changes)
    }

    @Test
    fun `manually cleared field is an explicit empty change`() {
        val result = BatchTagEditEvaluator.evaluate(
            values = mapOf("title" to ""),
            initialValues = mapOf("title" to "Existing title"),
            clearFields = emptySet()
        )

        assertEquals(mapOf("title" to ""), result.changes)
    }

    @Test
    fun `clear dialog field is applied even when initially empty`() {
        val result = BatchTagEditEvaluator.evaluate(
            values = mapOf("title" to ""),
            initialValues = mapOf("title" to ""),
            clearFields = setOf("title")
        )

        assertEquals(mapOf("title" to ""), result.changes)
    }

    @Test
    fun `invalid normalization rejects the whole evaluation`() {
        val result = BatchTagEditEvaluator.evaluate(
            values = mapOf("title" to "New title", "gain" to "bad"),
            initialValues = mapOf("title" to "Existing title", "gain" to "-6.0 dB"),
            clearFields = emptySet(),
            normalize = { field, value -> if (field == "gain") null else value }
        )

        assertEquals(emptyMap<String, String>(), result.changes)
        assertEquals("gain", result.invalidField)
    }

    @Test
    fun `single row edit creates only one target entry`() {
        val entries = BatchTagEditEvaluator.entriesFor(
            targetPaths = listOf("/music/una-cancion.mp3"),
            changes = mapOf("title" to "Nuevo título")
        )

        assertEquals(1, entries.size)
        assertEquals("/music/una-cancion.mp3", entries.single().first)
        assertEquals(mapOf("title" to "Nuevo título"), entries.single().second)
    }

    @Test
    fun `one hundred rows keep their own targets`() {
        val paths = (1..100).map { "/music/cancion-$it.mp3" }

        val entries = BatchTagEditEvaluator.entriesFor(
            targetPaths = paths,
            changes = mapOf("title" to "Nuevo título")
        )

        assertEquals(100, entries.size)
        assertEquals(paths, entries.map { it.first })
        assertNotSame(entries.first().second, entries.last().second)
    }

    @Test
    fun `batch targets keep independent change maps`() {
        val entries = BatchTagEditEvaluator.entriesFor(
            targetPaths = listOf("/music/uno.mp3", "/music/dos.mp3"),
            changes = mapOf("artist" to "Artista")
        )

        assertEquals(2, entries.size)
        assertEquals(entries[0].second, entries[1].second)
        assertNotSame(entries[0].second, entries[1].second)
    }
}
