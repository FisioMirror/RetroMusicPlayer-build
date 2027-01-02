package code.name.monkey.retromusic.activities.tageditor

import org.junit.Assert.assertEquals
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
}
