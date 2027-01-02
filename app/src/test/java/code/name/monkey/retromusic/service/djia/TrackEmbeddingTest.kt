/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackEmbeddingTest {
    @Test
    fun mismaPistaTieneCosenoUno() {
        val embedding = TrackEmbedding.from(
            TrackSimilarity.Profile(bpm = 120, energy = 0.7f, mood = "happy", genre = "rock", year = 2020)
        )

        assertEquals(1f, TrackEmbedding.cosine(embedding, embedding), 0.001f)
    }

    @Test
    fun datosAusentesSonNeutrales() {
        val empty = TrackEmbedding.from(TrackSimilarity.Profile())
        val partial = TrackEmbedding.from(TrackSimilarity.Profile(bpm = 120))

        assertEquals(0.5f, TrackEmbedding.cosine(empty, empty), 0.001f)
        assertTrue(TrackEmbedding.cosine(empty, partial) in 0f..1f)
    }

    @Test
    fun rankingConservaComportamientoSinPesoDeEmbedding() {
        val seed = TrackSimilarity.Profile(bpm = 120)
        val candidates = listOf(
            TrackSimilarity.Profile(bpm = 180) to "lejos",
            TrackSimilarity.Profile(bpm = 120) to "cerca"
        )

        assertEquals(
            listOf("cerca", "lejos"),
            TrackSimilarity.rankSimilar(seed, candidates, 2)
        )
    }
}
