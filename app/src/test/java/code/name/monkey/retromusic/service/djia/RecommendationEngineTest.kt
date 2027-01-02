package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.service.djia.RecommendationEngine.RecCandidate
import code.name.monkey.retromusic.service.djia.RecommendationEngine.RecOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationEngineTest {

    @Test
    fun candidatasVaciasDevuelvenListaVacia() {
        val seed = TrackSimilarity.Profile(bpm = 120)
        assertTrue(RecommendationEngine.recommend(seed, emptyList(), RecOptions()).isEmpty())
    }

    @Test
    fun excluyeCancionesEnExcludeSongIds() {
        val seed = TrackSimilarity.Profile(bpm = 120)
        val c1 = RecCandidate(1, TrackSimilarity.Profile(bpm = 120))
        val c2 = RecCandidate(2, TrackSimilarity.Profile(bpm = 60))
        val result = RecommendationEngine.recommend(
            seed, listOf(c1, c2), RecOptions(excludeSongIds = setOf(1L))
        )
        assertEquals(listOf(2L), result.map { it.songId })
    }

    @Test
    fun excluyeRecientementeReproduciadasCuandoAvoidEstaActivado() {
        val seed = TrackSimilarity.Profile(bpm = 120)
        val c1 = RecCandidate(1, TrackSimilarity.Profile(bpm = 120))
        val c2 = RecCandidate(2, TrackSimilarity.Profile(bpm = 60))
        val opts = RecOptions(recentlyPlayedSongIds = setOf(1L), avoidRecentlyPlayed = true)
        assertEquals(
            listOf(2L),
            RecommendationEngine.recommend(seed, listOf(c1, c2), opts).map { it.songId }
        )
    }

    @Test
    fun noExcluyeRecientementeReproduciadasCuandoAvoidEstaDesactivado() {
        val seed = TrackSimilarity.Profile(bpm = 120)
        val c1 = RecCandidate(1, TrackSimilarity.Profile(bpm = 120))
        val c2 = RecCandidate(2, TrackSimilarity.Profile(bpm = 60))
        val opts = RecOptions(recentlyPlayedSongIds = setOf(1L), avoidRecentlyPlayed = false)
        val result = RecommendationEngine.recommend(seed, listOf(c1, c2), opts)
        assertEquals(2, result.size)
    }

    @Test
    fun avoidSameArtistAsSeedExcluyeMismoArtista() {
        val seed = TrackSimilarity.Profile(bpm = 120, artistId = 42)
        val misma = RecCandidate(1, TrackSimilarity.Profile(bpm = 120, artistId = 42))
        val distinta = RecCandidate(2, TrackSimilarity.Profile(bpm = 60, artistId = 7))
        val opts = RecOptions(avoidSameArtistAsSeed = true, seedArtistId = 42L)
        assertEquals(
            listOf(2L),
            RecommendationEngine.recommend(seed, listOf(misma, distinta), opts).map { it.songId }
        )
    }

    @Test
    fun ordenScoreDescendente() {
        val seed = TrackSimilarity.Profile(bpm = 120, artistId = 1)
        val baja = RecCandidate(2, TrackSimilarity.Profile(bpm = 200, artistId = 9))
        val alta = RecCandidate(1, TrackSimilarity.Profile(bpm = 120, artistId = 9))
        val result = RecommendationEngine.recommend(seed, listOf(baja, alta), RecOptions(limit = 10))
        assertEquals(listOf(1L, 2L), result.map { it.songId })
        assertTrue(result[0].score > result[1].score)
    }

    @Test
    fun ordenEmpatePorSongIdAscendente() {
        val seed = TrackSimilarity.Profile() // todo neutro -> todas 0.5f
        val result = RecommendationEngine.recommend(
            seed,
            listOf(
                RecCandidate(10, TrackSimilarity.Profile()),
                RecCandidate(5, TrackSimilarity.Profile()),
                RecCandidate(7, TrackSimilarity.Profile())
            ),
            RecOptions(limit = 10)
        )
        assertEquals(listOf(5L, 7L, 10L), result.map { it.songId })
    }

    @Test
    fun motivoMismoArtista() {
        val seed = TrackSimilarity.Profile(artistId = 42, genre = "jazz", mood = "calm")
        val result = RecommendationEngine.recommend(
            seed,
            listOf(RecCandidate(1, TrackSimilarity.Profile(artistId = 42, genre = "opera", mood = "energetic"))),
            RecOptions(limit = 10)
        )
        assertEquals(1, result.size)
        assertEquals("Del mismo artista", result[0].reason)
    }

    @Test
    fun motivoMismoGenero() {
        val seed = TrackSimilarity.Profile(genre = "progressive rock", artistId = -1)
        val result = RecommendationEngine.recommend(
            seed,
            listOf(RecCandidate(1, TrackSimilarity.Profile(genre = "progressive metal", artistId = 7))),
            RecOptions(limit = 10)
        )
        assertEquals("De tu género", result[0].reason)
    }

    @Test
    fun motivoMismoAnimo() {
        val seed = TrackSimilarity.Profile(mood = "happy", genre = "jazz", artistId = -1)
        val result = RecommendationEngine.recommend(
            seed,
            listOf(RecCandidate(1, TrackSimilarity.Profile(mood = "happy", genre = "classical", artistId = 7))),
            RecOptions(limit = 10)
        )
        assertEquals("Mismo ánimo", result[0].reason)
    }

    @Test
    fun motivoPredeterminadoParecida() {
        val seed = TrackSimilarity.Profile(genre = "jazz", mood = "calm", artistId = -1)
        val result = RecommendationEngine.recommend(
            seed,
            listOf(RecCandidate(1, TrackSimilarity.Profile(genre = "rock", mood = "energetic", artistId = 7))),
            RecOptions(limit = 10)
        )
        assertEquals("Parecida", result[0].reason)
    }

    @Test
    fun limiteCeroONegativoDevuelvenVacia() {
        val seed = TrackSimilarity.Profile(bpm = 120)
        val c = RecCandidate(1, TrackSimilarity.Profile(bpm = 120))
        assertTrue(RecommendationEngine.recommend(seed, listOf(c), RecOptions(limit = 0)).isEmpty())
        assertTrue(RecommendationEngine.recommend(seed, listOf(c), RecOptions(limit = -3)).isEmpty())
    }

    @Test
    fun limiteAcotaResultados() {
        val seed = TrackSimilarity.Profile()
        val candidates = (1..5).map { RecCandidate(it.toLong(), TrackSimilarity.Profile()) }
        val result = RecommendationEngine.recommend(seed, candidates, RecOptions(limit = 3))
        assertEquals(3, result.size)
    }

    @Test
    fun camposAusentesNoRompenYNoExcluyen() {
        val seed = TrackSimilarity.Profile()
        val cand = RecCandidate(
            1,
            TrackSimilarity.Profile(bpm = -1, energy = -1f, genre = "", mood = "", year = -1, artistId = -1, albumId = -1)
        )
        val result = RecommendationEngine.recommend(seed, listOf(cand), RecOptions(limit = 10))
        assertEquals(1, result.size)
        assertTrue(result[0].score.isFinite())
        assertEquals(0.5f, result[0].score, 0.001f)
    }

    @Test
    fun determinismoMismoInputMismoOutput() {
        val seed = TrackSimilarity.Profile(
            bpm = 120, energy = 0.7f, genre = "rock pop", mood = "happy", year = 2000, artistId = 5, albumId = 2
        )
        val candidates = listOf(
            RecCandidate(3, TrackSimilarity.Profile(bpm = 118, genre = "rock", mood = "happy", artistId = 5)),
            RecCandidate(1, TrackSimilarity.Profile(bpm = 200, genre = "jazz", mood = "calm", artistId = 9)),
            RecCandidate(2, TrackSimilarity.Profile(bpm = 120, genre = "pop", mood = "energetic", artistId = 5))
        )
        val opts = RecOptions(recentlyPlayedSongIds = setOf(99L), avoidRecentlyPlayed = true, limit = 10)
        val r1 = RecommendationEngine.recommend(seed, candidates, opts)
        val r2 = RecommendationEngine.recommend(seed, candidates, opts)
        assertEquals(r1, r2)
    }

    @Test
    fun fatigaDeArtistaPenalizaSinExcluir() {
        val seed = TrackSimilarity.Profile(bpm = 120, artistId = 1)
        val recent = RecCandidate(1, TrackSimilarity.Profile(bpm = 120, artistId = 2))
        val other = RecCandidate(2, TrackSimilarity.Profile(bpm = 120, artistId = 3))
        val result = RecommendationEngine.recommend(
            seed,
            listOf(recent, other),
            RecOptions(recentlyPlayedArtistIds = setOf(2L), artistFatigue = true)
        )
        assertEquals(listOf(2L, 1L), result.map { it.songId })
        assertTrue(result[1].score < result[0].score)
    }

    @Test
    fun tasteSeedConGenerosDevuelveProfileConGenero() {
        val profile = RecommendationEngine.tasteSeed(
            listOf(TasteWeight("rock", 3.0f), TasteWeight("jazz", 1.0f)),
            listOf(TasteWeight("The Beatles", 2.0f))
        )
        assertNotNull(profile)
        assertEquals("rock", profile!!.genre)
        assertEquals(-1L, profile!!.artistId)
    }

    @Test
    fun tasteSeedSinGenerosDevuelveNull() {
        assertNull(RecommendationEngine.tasteSeed(emptyList(), listOf(TasteWeight("rock", 2.0f))))
        assertNull(RecommendationEngine.tasteSeed(emptyList(), emptyList()))
    }
}
