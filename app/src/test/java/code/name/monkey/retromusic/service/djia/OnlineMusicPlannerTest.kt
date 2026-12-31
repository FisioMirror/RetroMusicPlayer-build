package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.network.OnlineTrackCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineMusicPlannerTest {

    @Test
    fun onlineExcluyeLaSemillaYPriorizaElMismoArtista() {
        val seed = candidate(title = "Canción", artist = "Artista", duration = 180)
        val sameArtist = candidate(
            title = "Canción (Live)",
            artist = "Artista",
            duration = 190,
            providerId = "live"
        )
        val otherArtist = candidate(
            title = "Canción",
            artist = "Otro",
            duration = 180,
            providerId = "other"
        )

        val result = OnlineRecommendationPlanner.rank(
            seedTitle = seed.title.orEmpty(),
            seedArtist = seed.artist.orEmpty(),
            seedDurationSeconds = seed.durationSeconds,
            candidates = listOf(seed, otherArtist, sameArtist)
        )

        assertEquals(2, result.size)
        assertEquals("live", result.first().candidate.providerId)
        assertTrue(result.none { it.candidate.providerId == seed.providerId })
    }

    @Test
    fun onlineNormalizaAcentosYRespetaElLimite() {
        val candidates = listOf(
            candidate(title = "Canción", artist = "Artista", providerId = "1"),
            candidate(title = "Otra", artist = "Artista", providerId = "2"),
            candidate(title = "Tercera", artist = "Artista", providerId = "3")
        )

        val result = OnlineRecommendationPlanner.rank(
            seedTitle = " Cancion ",
            seedArtist = "ARTISTA",
            seedDurationSeconds = 180,
            candidates = candidates,
            limit = 1
        )

        assertEquals(1, result.size)
        assertEquals("2", result.single().candidate.providerId)
    }

    @Test
    fun onlineEliminaDuplicadosNormalizados() {
        val candidates = listOf(
            candidate(title = "Canción", artist = "Artista", providerId = "first"),
            candidate(title = " Cancion ", artist = "ARTISTA", providerId = "duplicate")
        )
        val result = OnlineRecommendationPlanner.rank(
            seedTitle = "Semilla",
            seedArtist = "Otro",
            seedDurationSeconds = 180,
            candidates = candidates
        )
        assertEquals(1, result.size)
        assertEquals("first", result.single().candidate.providerId)
    }

    @Test
    fun transferenciaExactaQuedaMarcadaComoCoincidente() {
        val source = TransferTrack("Canción", "Artista", "Álbum", 180)
        val match = TransferMatch(
            provider = "Deezer",
            providerId = "42",
            title = "Cancion",
            artist = "ARTISTA",
            album = "Album",
            durationSeconds = 180
        )

        val item = PlaylistTransferPlanner.plan(
            listOf(source),
            mapOf(0 to listOf(match))
        ).single()

        assertEquals(TransferStatus.MATCHED, item.status)
        assertEquals("42", item.match?.providerId)
        assertTrue(item.score >= PlaylistTransferPlanner.DEFAULT_THRESHOLD)
    }

    @Test
    fun transferenciaBajaQuedaParaRevisionYConservaElMejorCandidato() {
        val source = TransferTrack("Canción", "Artista", durationSeconds = 180)
        val low = TransferMatch("Deezer", "low", "Otro", "Otro", durationSeconds = 20)
        val high = TransferMatch("Deezer", "high", "Canción (Live)", "Artista", durationSeconds = 190)

        val item = PlaylistTransferPlanner.plan(
            listOf(source),
            mapOf(0 to listOf(low, high)),
            threshold = 99f
        ).single()

        assertEquals(TransferStatus.NEEDS_REVIEW, item.status)
        assertEquals("high", item.match?.providerId)
    }

    @Test
    fun transferenciaSinCandidatosQuedaSinCoincidencia() {
        val item = PlaylistTransferPlanner.plan(
            listOf(TransferTrack("Desconocida", "Desconocido")),
            emptyMap()
        ).single()

        assertEquals(TransferStatus.UNMATCHED, item.status)
        assertNull(item.match)
        assertEquals(0f, item.score, 0f)
    }

    @Test
    fun transferenciaAmbiguaRequiereRevision() {
        val source = TransferTrack("Canción", "Artista", durationSeconds = 180)
        val first = TransferMatch("Deezer", "1", "Canción", "Artista", durationSeconds = 180)
        val second = TransferMatch("Deezer", "2", "Canción", "Artista", durationSeconds = 180)

        val item = PlaylistTransferPlanner.plan(
            listOf(source),
            mapOf(0 to listOf(first, second))
        ).single()

        assertEquals(TransferStatus.NEEDS_REVIEW, item.status)
    }

    private fun candidate(
        title: String,
        artist: String,
        duration: Int = 180,
        providerId: String = title
    ) = OnlineTrackCandidate(
        title = title,
        artist = artist,
        album = "Álbum",
        year = 2024,
        genre = null,
        durationSeconds = duration,
        coverUrl = null,
        source = "Deezer",
        previewUrl = "https://example.com/preview.mp3",
        providerId = providerId
    )
}
