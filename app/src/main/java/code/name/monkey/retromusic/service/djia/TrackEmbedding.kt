/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import kotlin.math.sqrt

/** Vector determinista ligero de metadatos; no es un modelo neuronal. */
data class TrackEmbedding(val values: List<Float>) {
    companion object {
        fun from(profile: TrackSimilarity.Profile): TrackEmbedding {
            val values = mutableListOf(
                numeric(profile.bpm, 40, 250),
                numeric(profile.energy, 0f, 1f),
                numeric(profile.year, 1900, 2100)
            )
            val text = "${profile.mood.trim()}|${profile.genre.trim()}".lowercase()
            if (text == "|") {
                repeat(4) { values += 0.5f }
            } else {
                val bucket = Math.floorMod(text.hashCode(), 4)
                repeat(4) { values += if (it == bucket) 1f else 0f }
            }
            return TrackEmbedding(values)
        }

        fun cosine(a: TrackEmbedding, b: TrackEmbedding): Float {
            if (a.values.isEmpty() || a.values.size != b.values.size) return 0.5f
            if (a.values.all { it == 0.5f } || b.values.all { it == 0.5f }) return 0.5f
            var dot = 0f
            var normA = 0f
            var normB = 0f
            for (i in a.values.indices) {
                dot += a.values[i] * b.values[i]
                normA += a.values[i] * a.values[i]
                normB += b.values[i] * b.values[i]
            }
            if (normA <= 0f || normB <= 0f) return 0.5f
            return (dot / (sqrt(normA) * sqrt(normB))).coerceIn(0f, 1f)
        }

        private fun numeric(value: Int, min: Int, max: Int): Float =
            if (value < 0) 0.5f else ((value.coerceIn(min, max) - min).toFloat() / (max - min))

        private fun numeric(value: Float, min: Float, max: Float): Float =
            if (value < 0f || !value.isFinite()) 0.5f else
                ((value.coerceIn(min, max) - min) / (max - min))
    }
}
