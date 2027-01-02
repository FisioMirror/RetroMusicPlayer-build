package code.name.monkey.retromusic.service.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteStatsAggregatorTest {

    private fun listen(epochSec: Long, artist: String = "A", track: String = "T", album: String = "Al"): RemoteListen =
        RemoteListen(epochSec, artist, track, album)

    @Test
    fun vaciaDevuelveTotalCeroYListasVacias() {
        val stats = RemoteStatsAggregator.aggregate(emptyList())

        assertEquals(0, stats.totalListens)
        assertNull(stats.periodFromEpochSec)
        assertNull(stats.periodToEpochSec)
        assertTrue(stats.topArtists.isEmpty())
        assertTrue(stats.topTracks.isEmpty())
        assertTrue(stats.topAlbums.isEmpty())
        assertTrue(stats.dailyCounts.isEmpty())
    }

    @Test
    fun topArtistasPorFrecuenciaConEmpateAlfabetico() {
        val stats = RemoteStatsAggregator.aggregate(listOf(
            listen(100, "Banda B"),
            listen(101, "Banda A"),
            listen(102, "Banda A"),
            listen(103, "Banda C"),
            listen(104, "Banda C"),
        ), topN = 3)

        assertEquals(3, stats.topArtists.size)
        assertEquals("Banda A", stats.topArtists[0].name)
        assertEquals(2, stats.topArtists[0].count)
        assertEquals("Banda C", stats.topArtists[1].name)
        assertEquals(2, stats.topArtists[1].count)
        assertEquals("Banda B", stats.topArtists[2].name)
        assertEquals(1, stats.topArtists[2].count)
    }

    @Test
    fun topTracksYAlbumsIndependientes() {
        val stats = RemoteStatsAggregator.aggregate(listOf(
            listen(100, "Artista X", "Track 1", "Album 1"),
            listen(101, "Artista X", "Track 1", "Album 2"),
            listen(102, "Artista Y", "Track 2", "Album 1"),
        ))

        assertEquals(listOf("Track 1", "Track 2"), stats.topTracks.map { it.name })
        assertEquals(listOf("Album 1", "Album 2"), stats.topAlbums.map { it.name })
    }

    @Test
    fun camposBlankIgnoradosPorCampoIndependientemente() {
        // Un campo blank no se cuenta en SU categoría, pero el listen sí cuenta en las demás.
        val stats = RemoteStatsAggregator.aggregate(listOf(
            listen(100, "", "Track 1", "Album 1"),    // artista blank
            listen(101, "Artista A", "Track 2", ""),  // álbum blank
        ))

        assertEquals(1, stats.topArtists.size)               // solo "Artista A" (blank de listen100 ignorado)
        assertEquals("Artista A", stats.topArtists[0].name)
        assertEquals(2, stats.topTracks.size)                // "Track 1" y "Track 2" (cuentan pese a los blanks)
        assertEquals(1, stats.topAlbums.size)                // solo "Album 1" (blank de listen101 ignorado)
    }

    @Test
    fun periodoMinMaxDeListenedAt() {
        val stats = RemoteStatsAggregator.aggregate(listOf(
            listen(1000),
            listen(2000),
            listen(1500),
        ))

        assertEquals(1000L, stats.periodFromEpochSec)
        assertEquals(2000L, stats.periodToEpochSec)
    }

    @Test
    fun dailyCountsAgrupaPorEpochDayUTCyOrdenaAsc() {
        // Día 20000 (medianoche UTC) y día 20001.
        val dayMs = 86_400_000L
        val dayStart = 20_000L * dayMs / 1000 // epoch sec del día 20000
        val stats = RemoteStatsAggregator.aggregate(listOf(
            listen(dayStart, "A"),
            listen(dayStart + 3600, "A"), // mismo día UTC
            listen(dayStart + 86400, "B"), // día siguiente UTC
        ))

        assertEquals(2, stats.dailyCounts.size)
        // Día 20000 desde epoch = 2024-10-04 (19723 días a 2024-01-01 + 277 días = 4 de octubre).
        assertEquals("2024-10-04", stats.dailyCounts[0].name)
        assertEquals(2, stats.dailyCounts[0].count)
        assertEquals(1, stats.dailyCounts[1].count)
    }

    @Test
    fun determinismoMismasEntradasMismoResultado() {
        val listens = listOf(listen(100, "B", "t1", "a1"), listen(200, "A", "t2", "a2"))
        val s1 = RemoteStatsAggregator.aggregate(listens)
        val s2 = RemoteStatsAggregator.aggregate(listens)

        assertEquals(s1, s2)
    }

    @Test
    fun deduplicateEliminaReimportacionesPeroConservaListensDistintos() {
        val original = listen(100, "A", "T", "Al")
        val sameTimestampDifferentTrack = listen(100, "A", "Otra", "Al")
        val result = RemoteStatsAggregator.deduplicate(listOf(original, original, sameTimestampDifferentTrack))

        assertEquals(2, result.size)
        assertEquals(listOf(original, sameTimestampDifferentTrack), result)
    }

    @Test
    fun topNRespetado() {
        val stats = RemoteStatsAggregator.aggregate(listOf(
            listen(100, "A"),
            listen(101, "B"),
            listen(102, "C"),
        ), topN = 2)

        assertEquals(2, stats.topArtists.size)
    }

    @Test
    fun unSoloListen() {
        val stats = RemoteStatsAggregator.aggregate(listOf(listen(12345, "Solo", "T", "Al")))

        assertEquals(1, stats.totalListens)
        assertEquals(12345L, stats.periodFromEpochSec)
        assertEquals(12345L, stats.periodToEpochSec)
        assertEquals(1, stats.topArtists.size)
        assertEquals(1, stats.topTracks.size)
        assertEquals(1, stats.topAlbums.size)
        assertEquals(1, stats.dailyCounts.size)
    }

    @Test
    fun listenConEpochCero() {
        val stats = RemoteStatsAggregator.aggregate(listOf(listen(0, "A", "T", "Al")))

        assertEquals(1, stats.totalListens)
        assertEquals(0L, stats.periodFromEpochSec)
        assertEquals(0L, stats.periodToEpochSec)
        assertFalse(stats.dailyCounts.isEmpty())
    }

    @Test
    fun totalListensIndependienteDeCamposBlank() {
        // Dos listens con campos blank aún cuentan en el total.
        val stats = RemoteStatsAggregator.aggregate(listOf(
            listen(100, "", "", ""),
            listen(200, "A", "", ""),
        ))

        assertEquals(2, stats.totalListens)
    }

    @Test
    fun topNConCeroNoDevuelveElementos() {
        val stats = RemoteStatsAggregator.aggregate(listOf(listen(100, "A")), topN = 0)

        assertTrue(stats.topArtists.isEmpty())
        assertTrue(stats.topTracks.isEmpty())
        assertTrue(stats.topAlbums.isEmpty())
    }
}
