package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedTasteWeightsTest {

    @Test
    fun `adjust creates new weight`() {
        val result = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 0.5f)
        assertEquals(1, result.size)
        assertEquals(0.5f, result["artist"]!!.weight, 0.001f)
    }

    @Test
    fun `adjust accumulates delta`() {
        var weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 0.3f)
        weights = LearnedTasteWeights.adjust(weights, "Artist", "Artist", 0.4f)
        assertEquals(0.7f, weights["artist"]!!.weight, 0.001f)
    }

    @Test
    fun `adjust clamps at +1`() {
        var weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 0.8f)
        weights = LearnedTasteWeights.adjust(weights, "Artist", "Artist", 0.5f)
        assertEquals(1.0f, weights["artist"]!!.weight, 0.001f)
    }

    @Test
    fun `adjust clamps at -1`() {
        var weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", -0.8f)
        weights = LearnedTasteWeights.adjust(weights, "Artist", "Artist", -0.5f)
        assertEquals(-1.0f, weights["artist"]!!.weight, 0.001f)
    }

    @Test
    fun `remove deletes weight`() {
        var weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 0.5f)
        weights = LearnedTasteWeights.remove(weights, "Artist")
        assertTrue(weights.isEmpty())
    }

    @Test
    fun `reset clears all weights`() {
        var weights = LearnedTasteWeights.adjust(emptyMap(), "A", "A", 0.5f)
        weights = LearnedTasteWeights.adjust(weights, "B", "B", 0.3f)
        weights = LearnedTasteWeights.reset()
        assertTrue(weights.isEmpty())
    }

    @Test
    fun `multiplierFor positive weight gives bonus`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 0.5f)
        assertEquals(1.5f, LearnedTasteWeights.multiplierFor(weights, "artist"), 0.001f)
    }

    @Test
    fun `multiplierFor negative weight gives penalty`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", -0.3f)
        assertEquals(0.7f, LearnedTasteWeights.multiplierFor(weights, "artist"), 0.001f)
    }

    @Test
    fun `multiplierFor unknown key returns 1`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 0.5f)
        assertEquals(1.0f, LearnedTasteWeights.multiplierFor(weights, "unknown"), 0.001f)
    }

    @Test
    fun `multiplierFor clamps at 0`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", -1.0f)
        assertEquals(0.0f, LearnedTasteWeights.multiplierFor(weights, "artist"), 0.001f)
    }

    @Test
    fun `multiplierFor clamps at 2`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 1.0f)
        assertEquals(2.0f, LearnedTasteWeights.multiplierFor(weights, "artist"), 0.001f)
    }

    @Test
    fun `applyToScores adjusts scores`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "rock", "Rock", 0.5f)
        val candidates = listOf("rock" to 0.6f, "pop" to 0.8f)
        val result = LearnedTasteWeights.applyToScores(weights, candidates)
        assertEquals(0.9f, result[0].second, 0.001f) // 0.6 * 1.5
        assertEquals(0.8f, result[1].second, 0.001f) // pop sin peso
    }

    @Test
    fun `applyToScores clamps at 1`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "rock", "Rock", 1.0f)
        val candidates = listOf("rock" to 0.8f)
        val result = LearnedTasteWeights.applyToScores(weights, candidates)
        assertEquals(1.0f, result[0].second, 0.001f) // 0.8 * 2.0 = 1.6 → clamped
    }

    @Test
    fun `applyToScores clamps at 0`() {
        val weights = LearnedTasteWeights.adjust(emptyMap(), "rock", "Rock", -1.0f)
        val candidates = listOf("rock" to 0.8f)
        val result = LearnedTasteWeights.applyToScores(weights, candidates)
        assertEquals(0.0f, result[0].second, 0.001f) // 0.8 * 0.0 = 0.0
    }

    @Test
    fun `toMap serializes correctly`() {
        var weights = LearnedTasteWeights.adjust(emptyMap(), "A", "A", 0.5f)
        weights = LearnedTasteWeights.adjust(weights, "B", "B", -0.3f)
        val map = LearnedTasteWeights.toMap(weights)
        assertEquals(0.5f, map["a"]!!, 0.001f)
        assertEquals(-0.3f, map["b"]!!, 0.001f)
    }

    @Test
    fun `fromMap deserializes correctly`() {
        val map = mapOf("artist" to 0.5f, "genre" to -0.2f)
        val weights = LearnedTasteWeights.fromMap(map)
        assertEquals(0.5f, weights["artist"]!!.weight, 0.001f)
        assertEquals(-0.2f, weights["genre"]!!.weight, 0.001f)
    }

    @Test
    fun `roundtrip toMap fromMap preserves weights`() {
        var weights = LearnedTasteWeights.adjust(emptyMap(), "Artist", "Artist", 0.7f)
        weights = LearnedTasteWeights.adjust(weights, "Genre", "Genre", -0.4f)
        val map = LearnedTasteWeights.toMap(weights)
        val restored = LearnedTasteWeights.fromMap(map)
        assertEquals(0.7f, restored["artist"]!!.weight, 0.001f)
        assertEquals(-0.4f, restored["genre"]!!.weight, 0.001f)
    }

    @Test
    fun `normalizeKey lowercases and trims`() {
        assertEquals("artist", LearnedTasteWeights.normalizeKey("  ArTiSt  "))
        assertEquals("genre", LearnedTasteWeights.normalizeKey("GENRE"))
    }

    @Test
    fun `genre key is namespaced and blank genres stay neutral`() {
        assertEquals("genre:rock", LearnedTasteWeights.genreKey(" Rock "))
        assertEquals("", LearnedTasteWeights.genreKey("  "))
    }

    @Test
    fun `adjust with blank key returns unchanged`() {
        val original = LearnedTasteWeights.adjust(emptyMap(), "A", "A", 0.5f)
        val result = LearnedTasteWeights.adjust(original, "", "Empty", 0.3f)
        assertEquals(original, result)
    }

    @Test
    fun `eviction removes oldest when exceeding max`() {
        var weights = emptyMap<String, LearnedWeight>()
        // Add MAX_ENTRIES + 1 entries
        for (i in 0..200) {
            weights = LearnedTasteWeights.adjust(
                weights, "key$i", "Key$i", 0.1f,
                nowMs = 1000L + i
            )
        }
        assertTrue(weights.size <= 200)
        // The oldest (key0) should be evicted
        assertTrue(weights.keys.none { it == "key0" })
    }

    @Test
    fun `json roundtrip preserves keys with punctuation`() {
        val key = "Artista, \"Especial\": \\\\ "
        val weights = LearnedTasteWeights.adjust(emptyMap(), key, key, 0.5f)

        val restored = LearnedTasteWeights.fromJson(
            LearnedTasteWeights.toJson(weights),
            nowMs = 123L
        )

        assertEquals(weights.keys, restored.keys)
        assertEquals(0.5f, restored.values.single().weight, 0.001f)
        assertEquals(123L, restored.values.single().updatedAtMs)
    }

    @Test
    fun `fromJson ignores malformed entries and invalid json`() {
        val restored = LearnedTasteWeights.fromJson(
            "{\"artist\":0.5,\"bad\":\"no\",\"null\":null}"
        )

        assertEquals(setOf("artist"), restored.keys)
        assertEquals(0.5f, restored["artist"]!!.weight, 0.001f)
        assertTrue(LearnedTasteWeights.fromJson("{invalid").isEmpty())
    }
}
