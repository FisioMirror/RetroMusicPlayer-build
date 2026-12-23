package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSimilarityTest {

    @Test
    fun perfilesIdenticosDanSimilaridadMaxima() {
        val p = TrackSimilarity.Profile(
            bpm = 120, energy = 0.8f, mood = "happy", genre = "rock",
            year = 2000, artistId = 7, albumId = 3
        )
        assertEquals(1f, TrackSimilarity.similarity(p, p), 0.001f)
    }

    @Test
    fun polosOpuestosDanBajaSimilaridad() {
        val seed = TrackSimilarity.Profile(bpm = 60, energy = 0.1f, mood = "calm", genre = "classical", year = 1970, artistId = 1, albumId = 1)
        val cand = TrackSimilarity.Profile(bpm = 180, energy = 0.9f, mood = "energetic", genre = "metal", year = 2020, artistId = 2, albumId = 2)
        val sim = TrackSimilarity.similarity(seed, cand)
        assertTrue(sim >= 0f && sim <= 1f)
        assertTrue(sim < 0.4f)
    }

    @Test
    fun camposVaciosAportanNeutroYNuncaExcluyen() {
        val empty = TrackSimilarity.Profile()
        val partial = TrackSimilarity.Profile(bpm = 120, energy = 0.8f)
        // Todo ausente -> 0.5f (punto medio neutral)
        assertEquals(0.5f, TrackSimilarity.similarity(empty, empty), 0.001f)
        // Uno completo y otro vacio: los campos ausentes siguen siendo 0.5f, mismo valor
        assertEquals(0.5f, TrackSimilarity.similarity(empty, partial), 0.001f)
        assertEquals(0.5f, TrackSimilarity.similarity(partial, empty), 0.001f)
    }

    @Test
    fun generoCoincidePorPrimerTokenIgnoreCase() {
        val base = TrackSimilarity.Profile(
            bpm = 120, energy = 0.8f, mood = "happy", genre = "progressive rock",
            year = 2000, artistId = 7, albumId = 3
        )
        // Mismo artista/album se excluyen para aislar la senal de genero
        val match = base.copy(genre = "progressive metal", artistId = 9, albumId = 11)
        val distinto = base.copy(genre = "classical", artistId = 9, albumId = 11)
        // Primer token "progressive" contenido -> 1f; todo lo demas igual -> promedio 1f
        assertEquals(1f, TrackSimilarity.similarity(base, match), 0.001f)
        // Genero distinto -> 0f en ese atributo, promedio 0.8f
        assertEquals(0.8f, TrackSimilarity.similarity(base, distinto), 0.001f)
    }

    @Test
    fun mismoArtistaYAlbumDanBonusPequeno() {
        val seed = TrackSimilarity.Profile(artistId = 42, albumId = 7)
        val base = TrackSimilarity.Profile()
        val mismoArtista = TrackSimilarity.Profile(artistId = 42)
        val mismoAlbum = TrackSimilarity.Profile(albumId = 7)
        val ambos = TrackSimilarity.Profile(artistId = 42, albumId = 7)

        assertEquals(0.5f, TrackSimilarity.similarity(seed, base), 0.001f)
        assertTrue(TrackSimilarity.similarity(seed, mismoArtista) > TrackSimilarity.similarity(seed, base))
        assertTrue(TrackSimilarity.similarity(seed, mismoAlbum) > TrackSimilarity.similarity(seed, base))
        assertTrue(TrackSimilarity.similarity(seed, ambos) > TrackSimilarity.similarity(seed, mismoArtista))
    }

    @Test
    fun rankSimilarOrdenaDescendenteYEsEstable() {
        val seed = TrackSimilarity.Profile(bpm = 120)
        // bpm 120 vs 120 -> 0.6f; 150 -> 0.4f; 120 -> 0.6f (empate con el primero)
        val result = TrackSimilarity.rankSimilar(
            seed,
            listOf(
                TrackSimilarity.Profile(bpm = 120) to "a",
                TrackSimilarity.Profile(bpm = 150) to "b",
                TrackSimilarity.Profile(bpm = 120) to "c"
            ),
            10
        )
        assertEquals(listOf("a", "c", "b"), result)
    }

    @Test
    fun rankSimilarRespetaLimite() {
        val seed = TrackSimilarity.Profile()
        val c = TrackSimilarity.Profile() to "x"
        assertEquals(emptyList<String>(), TrackSimilarity.rankSimilar(seed, listOf(c), 0))
        assertEquals(emptyList<String>(), TrackSimilarity.rankSimilar(seed, listOf(c), -5))
        assertEquals(listOf("x"), TrackSimilarity.rankSimilar(seed, listOf(c), 1))
        assertEquals(listOf("x"), TrackSimilarity.rankSimilar(seed, listOf(c), 100))
    }

    @Test
    fun nuncaProduceNiNaNNiFueraDeRango() {
        val seed = TrackSimilarity.Profile(bpm = 100, energy = 0.5f, mood = "happy", genre = "rock pop", year = 2000, artistId = 4, albumId = 8)
        val candidates = listOf(
            TrackSimilarity.Profile() to "a",
            TrackSimilarity.Profile(bpm = 300, energy = 0f, mood = "sad", genre = "opera", year = 1900, artistId = 9, albumId = 9) to "b",
            TrackSimilarity.Profile(bpm = 100, energy = 0.5f, mood = "happy", genre = "rock", year = 2000, artistId = 4, albumId = 8) to "c"
        )
        val sims = candidates.map { TrackSimilarity.similarity(seed, it.first) }
        sims.forEach {
            assertTrue(it.isFinite())
            assertTrue(it >= 0f && it <= 1f)
        }
        assertEquals(listOf("c", "a", "b"), TrackSimilarity.rankSimilar(seed, candidates, 10))
    }
}
